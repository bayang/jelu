package io.github.bayang.jelu.config

import io.github.bayang.jelu.dto.JeluUser
import io.github.bayang.jelu.security.ApiTokenAuthentication
import io.github.bayang.jelu.security.ApiTokenAuthenticationMixin
import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.beans.factory.BeanClassLoaderAware
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.convert.support.GenericConversionService
import org.springframework.core.serializer.Deserializer
import org.springframework.core.serializer.Serializer
import org.springframework.core.serializer.support.DeserializingConverter
import org.springframework.core.serializer.support.SerializingConverter
import org.springframework.security.core.session.SessionRegistry
import org.springframework.security.jackson.SecurityJacksonModules
import org.springframework.session.FindByIndexNameSessionRepository
import org.springframework.session.config.SessionRepositoryCustomizer
import org.springframework.session.jdbc.JdbcIndexedSessionRepository
import org.springframework.session.jdbc.config.annotation.web.http.EnableJdbcHttpSession
import org.springframework.session.security.SpringSessionBackedSessionRegistry
import org.springframework.session.web.http.CookieSerializer
import org.springframework.session.web.http.DefaultCookieSerializer
import org.springframework.session.web.http.HttpSessionIdResolver
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.jsontype.BasicPolymorphicTypeValidator
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URL
import java.time.Duration
import java.util.Date

const val UPDATE_SESSION_ATTRIBUTE_QUERY: String =
    "UPDATE %TABLE_NAME%_ATTRIBUTES\nSET ATTRIBUTE_BYTES = json(?)\nWHERE SESSION_PRIMARY_ID = ?\nAND ATTRIBUTE_NAME = ?\n"

const val CREATE_SESSION_ATTRIBUTE_QUERY: String =
    "INSERT INTO %TABLE_NAME%_ATTRIBUTES (SESSION_PRIMARY_ID, ATTRIBUTE_NAME, ATTRIBUTE_BYTES)\nVALUES (?, ?, json(?))\n"

const val DELETE_SESSIONS_BY_EXPIRY_TIME_QUERY: String =
    "DELETE FROM %TABLE_NAME% WHERE PRIMARY_ID IN (SELECT SESSION_PRIMARY_ID FROM %TABLE_NAME%_ATTRIBUTES WHERE ATTRIBUTE_NAME = 'org.springframework.session.security.SpringSessionBackedSessionInformation.EXPIRED' AND ATTRIBUTE_BYTES = 'true') OR EXPIRY_TIME < ?\n"

private val logger = KotlinLogging.logger {}

@EnableJdbcHttpSession
@Configuration
class SessionConfig : BeanClassLoaderAware {
    @Bean
    fun sessionCookieName() = "SESSION"

    @Bean
    fun sessionHeaderName() = "X-Auth-Token"

    @Bean
    fun httpSessionIdResolver(
        sessionHeaderName: String,
        cookieSerializer: CookieSerializer,
    ): HttpSessionIdResolver = SmartHttpSessionIdResolver(sessionHeaderName, cookieSerializer)

    @Bean
    fun cookieSerializer(sessionCookieName: String): CookieSerializer =
        DefaultCookieSerializer().apply {
            setCookieName(sessionCookieName)
        }

    @Bean
    fun sessionRegistry(sessionRepository: FindByIndexNameSessionRepository<*>): SessionRegistry =
        SpringSessionBackedSessionRegistry(sessionRepository)

    @Bean
    fun customizeSessionRepository(properties: JeluProperties) =
        SessionRepositoryCustomizer<JdbcIndexedSessionRepository> {
            it.setDefaultMaxInactiveInterval(Duration.ofSeconds(properties.session.duration))
            it.setCreateSessionAttributeQuery(CREATE_SESSION_ATTRIBUTE_QUERY)
            it.setUpdateSessionAttributeQuery(UPDATE_SESSION_ATTRIBUTE_QUERY)
            it.setDeleteSessionsByExpiryTimeQuery(DELETE_SESSIONS_BY_EXPIRY_TIME_QUERY)
        }

    // https://github.com/spring-projects/spring-session/issues/1011#issuecomment-919639470
    // @Bean("springSessionTransactionOperations")
    // fun springSessionTransactionOperations(): TransactionOperations {
    //     return TransactionOperations.withoutTransaction()
    // }

    private var classLoader: ClassLoader? = null

    @Bean("springSessionConversionService")
    fun springSessionConversionService(objectMapper: JsonMapper): GenericConversionService {
        val copy = objectMapper.rebuild()
        // https://docs.spring.io/spring-session/reference/configuration/jdbc.html#session-attributes-as-json
        val builder: BasicPolymorphicTypeValidator.Builder? =
            BasicPolymorphicTypeValidator
                .builder()
                .allowIfSubType(JeluUser::class.java)
                // An OIDC login keeps its claims as Spring decodes them: the issuer (iss) is a URL,
                // nbf a Date, and numbers from the user info endpoint are Longs. The allowlist of
                // SecurityJackson2Modules (used before Spring Boot 4) covered these; this one doesn't.
                .allowIfSubType(URL::class.java)
                .allowIfSubType(Date::class.java)
                .allowIfSubType(java.lang.Long::class.java)
        // Register Spring Security Jackson Modules
        copy.addModules(SecurityJacksonModules.getModules(classLoader!!, builder))
        copy.addMixIn(UserAgentWebAuthenticationDetails::class.java, UserAgentWebAuthenticationDetailsMixin::class.java)
        copy.addMixIn(ApiTokenAuthentication::class.java, ApiTokenAuthenticationMixin::class.java)
        val converter = GenericConversionService()
        val built = copy.build()
        converter.addConverter(Any::class.java, ByteArray::class.java, SerializingConverter(JsonSerializer(built)))
        converter.addConverter(ByteArray::class.java, Any::class.java, DeserializingConverter(JsonDeserializer(built)))
        return converter
    }

    override fun setBeanClassLoader(classLoader: ClassLoader) {
        this.classLoader = classLoader
    }

    class JsonSerializer internal constructor(
        private val objectMapper: JsonMapper,
    ) : Serializer<Any> {
        @Throws(IOException::class)
        override fun serialize(
            `object`: Any,
            outputStream: OutputStream,
        ) {
            objectMapper.writeValue(outputStream, `object`)
        }
    }

    class JsonDeserializer internal constructor(
        private val objectMapper: JsonMapper,
    ) : Deserializer<Any> {
        @Throws(IOException::class)
        override fun deserialize(inputStream: InputStream): Any {
            try {
                return objectMapper.readValue(inputStream, Any::class.java)
            } catch (e: IOException) {
                logger.error(e) { "Failed to deserialize JSON" }
            }
            return Unit
        }
    }
}
