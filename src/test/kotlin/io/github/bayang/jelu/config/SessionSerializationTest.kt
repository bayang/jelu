package io.github.bayang.jelu.config

import io.github.bayang.jelu.dao.Provider
import io.github.bayang.jelu.dto.JeluUser
import io.github.bayang.jelu.dto.ROLE_USER
import io.github.bayang.jelu.dto.UserDto
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.core.convert.support.GenericConversionService
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContext
import org.springframework.security.core.context.SecurityContextImpl
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
import org.springframework.security.oauth2.core.oidc.OidcIdToken
import org.springframework.security.oauth2.core.oidc.OidcUserInfo
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser
import java.net.URI
import java.time.Instant
import java.util.Date
import java.util.UUID

/**
 * A login's security context survives the trip into the session store and back.
 */
@SpringBootTest
class SessionSerializationTest(
    @Autowired @Qualifier("springSessionConversionService") private val conversionService: GenericConversionService,
) {
    private fun roundTrip(context: SecurityContext): Any? {
        val bytes = conversionService.convert(context, ByteArray::class.java)
        return conversionService.convert(bytes, Any::class.java)
    }

    @Test
    fun returningOidcUserSurvivesTheSession() {
        // What AppOAuth2UserServiceConfiguration builds when a user who already exists logs in with
        // OIDC: the JeluUser keeps the OidcUser, with its claims as Spring decodes them: the issuer
        // as a URL, nbf as a Date, and numbers from the user info endpoint as Longs.
        val now = Instant.now()
        val claims =
            mapOf(
                "iss" to URI.create("https://id.example.com/realm").toURL(),
                "sub" to "alex",
                "aud" to listOf("jelu"),
                "iat" to now,
                "exp" to now.plusSeconds(300),
                "nbf" to Date.from(now),
                "email" to "alex@example.com",
                "email_verified" to true,
            )
        val oidcUser =
            DefaultOidcUser(
                listOf(SimpleGrantedAuthority("OIDC_USER")),
                OidcIdToken("id-token", now, now.plusSeconds(300), claims),
                OidcUserInfo(mapOf("sub" to "alex", "email" to "alex@example.com", "updated_at" to now.epochSecond)),
            )
        val user = UserDto(UUID.randomUUID(), now, "alex@example.com", "x", now, false, Provider.OIDC)
        val jeluUser = JeluUser(user, oidcUser = oidcUser)
        val context = SecurityContextImpl(OAuth2AuthenticationToken(jeluUser, jeluUser.authorities, "keycloak"))

        val restored = roundTrip(context)

        Assertions.assertInstanceOf(SecurityContext::class.java, restored)
        val principal = (restored as SecurityContext).authentication!!.principal
        Assertions.assertInstanceOf(JeluUser::class.java, principal)
        principal as JeluUser
        Assertions.assertEquals("alex@example.com", principal.user.login)
        Assertions.assertEquals(setOf(ROLE_USER), principal.authorities.map { it.authority }.toSet())
        Assertions.assertEquals(URI.create("https://id.example.com/realm").toURL(), principal.claims["iss"])
        Assertions.assertEquals(now.epochSecond, principal.userInfo?.claims?.get("updated_at"))
    }
}
