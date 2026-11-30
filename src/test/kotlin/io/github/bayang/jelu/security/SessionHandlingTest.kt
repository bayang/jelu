package io.github.bayang.jelu.security

import io.github.bayang.jelu.dto.CreateApiTokenDto
import io.github.bayang.jelu.dto.CreateUserDto
import io.github.bayang.jelu.dto.UserDto
import io.github.bayang.jelu.service.ApiTokenService
import io.github.bayang.jelu.service.UserService
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.jdbc.core.JdbcTemplate
import java.net.CookieManager
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.Base64

/**
 * Which requests open a session, and which login a session ends up holding.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SessionHandlingTest(
    @Autowired private val userService: UserService,
    @Autowired private val apiTokenService: ApiTokenService,
    @Autowired private val jdbcTemplate: JdbcTemplate,
) {
    @LocalServerPort
    private var port: Int = 0

    private lateinit var first: UserDto
    private lateinit var second: UserDto

    @BeforeAll
    fun setupUsers() {
        first = userService.save(CreateUserDto(login = "sessionuser1", password = "1234", admin = false))
        second = userService.save(CreateUserDto(login = "sessionuser2", password = "5678", admin = false))
    }

    @AfterAll
    fun tearDown() {
        listOf(first, second).forEach { user ->
            apiTokenService.findByUserId(user.id!!).forEach {
                apiTokenService.revokeToken(it.id, user.id!!, isAdmin = true)
            }
            userService.deleteUser(user.id!!)
        }
    }

    private fun sessionCount(): Int = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM SPRING_SESSION", Int::class.java)!!

    private fun get(
        client: HttpClient,
        path: String,
        vararg headers: String,
    ): HttpResponse<String> {
        val builder = HttpRequest.newBuilder(URI.create("http://localhost:$port$path")).GET()
        if (headers.isNotEmpty()) {
            builder.headers(*headers)
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString())
    }

    private fun basic(
        login: String,
        password: String,
    ) = "Basic " + Base64.getEncoder().encodeToString("$login:$password".toByteArray())

    private fun browser(): HttpClient = HttpClient.newBuilder().cookieHandler(CookieManager()).build()

    @Test
    fun setupStatusOpensNoSession() {
        val before = sessionCount()
        val res = get(HttpClient.newHttpClient(), "/api/v1/setup/status")
        Assertions.assertEquals(200, res.statusCode())
        Assertions.assertTrue(res.headers().allValues("Set-Cookie").isEmpty())
        Assertions.assertEquals(before, sessionCount())
    }

    @Test
    fun apiTokenRequestOpensNoSession() {
        val token =
            apiTokenService
                .createToken(CreateApiTokenDto(name = "session-test", scopes = listOf("books:read", "reading:read")), first.id!!)
                .rawToken
        val client = HttpClient.newHttpClient()
        val before = sessionCount()
        repeat(3) {
            val res = get(client, "/api/v1/userbooks?size=1", "Authorization", "Bearer $token")
            Assertions.assertEquals(200, res.statusCode())
            Assertions.assertTrue(res.headers().allValues("Set-Cookie").isEmpty())
        }
        Assertions.assertEquals(before, sessionCount())
    }

    @Test
    fun loginIsKeptInTheSession() {
        val client = browser()
        Assertions.assertEquals(200, get(client, "/api/v1/users/me", "Authorization", basic("sessionuser1", "1234")).statusCode())
        val me = get(client, "/api/v1/users/me")
        Assertions.assertEquals(200, me.statusCode())
        Assertions.assertTrue(me.body().contains("\"login\":\"sessionuser1\""), me.body())
    }

    @Test
    fun aNewLoginReplacesTheSessionsPreviousOne() {
        // The setup flow does this: the browser holds a session for one login (the setup user)
        // and then logs in as another (the first real user). Later requests carry only the cookie.
        val client = browser()
        get(client, "/api/v1/users/me", "Authorization", basic("sessionuser1", "1234"))
        Assertions.assertEquals(200, get(client, "/api/v1/users/me", "Authorization", basic("sessionuser2", "5678")).statusCode())
        val me = get(client, "/api/v1/users/me")
        Assertions.assertEquals(200, me.statusCode())
        Assertions.assertTrue(me.body().contains("\"login\":\"sessionuser2\""), me.body())
    }
}
