package io.github.bayang.jelu.security

import io.github.bayang.jelu.service.UserService
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.net.CookieManager
import java.net.URI
import java.net.URLDecoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

/**
 * An OAuth2 login still works when LDAP is enabled too.
 *
 * The provider is a MockWebServer answering the token and user info requests; the LDAP server is
 * never contacted, the OAuth2 login must simply not depend on it.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LdapWithOAuth2LoginTest(
    @Autowired private val userService: UserService,
) {
    @LocalServerPort
    private var port: Int = 0

    companion object {
        private const val EMAIL = "oauth2-with-ldap@example.com"

        private val provider =
            MockWebServer().apply {
                dispatcher =
                    object : Dispatcher() {
                        override fun dispatch(request: RecordedRequest): MockResponse =
                            when (request.requestUrl?.encodedPath) {
                                "/token" -> json("""{"access_token":"access","token_type":"Bearer","expires_in":3600}""")
                                "/userinfo" -> json("""{"id":"$EMAIL","email":"$EMAIL"}""")
                                else -> MockResponse().setResponseCode(404)
                            }
                    }
                start()
            }

        private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("jelu.auth.ldap.enabled") { true }
            registry.add("jelu.auth.ldap.url") { "ldap://127.0.0.1:1/dc=example,dc=com" }
            registry.add("jelu.auth.ldap.userDnPatterns[0]") { "uid={0},ou=people" }
            registry.add("jelu.auth.oauth2AccountCreation") { true }
            registry.add("jelu.auth.proxy.enabled") { false }
            val prefix = "spring.security.oauth2.client"
            registry.add("$prefix.registration.stub.client-id") { "jelu" }
            registry.add("$prefix.registration.stub.client-secret") { "secret" }
            registry.add("$prefix.registration.stub.scope") { "email" }
            registry.add("$prefix.registration.stub.authorization-grant-type") { "authorization_code" }
            registry.add("$prefix.registration.stub.redirect-uri") { "{baseUrl}/login/oauth2/code/{registrationId}" }
            registry.add("$prefix.provider.stub.authorization-uri") { provider.url("/authorize").toString() }
            registry.add("$prefix.provider.stub.token-uri") { provider.url("/token").toString() }
            registry.add("$prefix.provider.stub.user-info-uri") { provider.url("/userinfo").toString() }
            registry.add("$prefix.provider.stub.user-name-attribute") { "id" }
        }
    }

    @AfterAll
    fun tearDown() {
        userService.findByLogin(EMAIL).forEach { userService.deleteUser(it.id!!) }
        provider.shutdown()
    }

    private fun get(
        client: HttpClient,
        url: String,
    ): HttpResponse<String> = client.send(HttpRequest.newBuilder(URI.create(url)).GET().build(), HttpResponse.BodyHandlers.ofString())

    @Test
    fun oauth2LoginWorksWithLdapEnabled() {
        val browser = HttpClient.newBuilder().cookieHandler(CookieManager()).build()

        val authorize = get(browser, "http://localhost:$port/oauth2/authorization/stub")
        Assertions.assertEquals(302, authorize.statusCode())
        val state =
            URI
                .create(authorize.headers().firstValue("Location").get())
                .rawQuery
                .split("&")
                .first { it.startsWith("state=") }
                .let { URLDecoder.decode(it.removePrefix("state="), Charsets.UTF_8) }

        // what the provider redirects the browser back to once the user has signed in
        val callback = get(browser, "http://localhost:$port/login/oauth2/code/stub?code=thecode&state=$state")
        Assertions.assertEquals(302, callback.statusCode())
        Assertions.assertEquals("http://localhost:$port/?server_redirect=Y", callback.headers().firstValue("Location").get())

        val me = get(browser, "http://localhost:$port/api/v1/users/me")
        Assertions.assertEquals(200, me.statusCode())
        Assertions.assertTrue(me.body().contains("\"login\":\"$EMAIL\""), me.body())
    }
}
