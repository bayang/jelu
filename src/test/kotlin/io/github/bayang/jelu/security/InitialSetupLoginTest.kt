package io.github.bayang.jelu.security

import io.github.bayang.jelu.controllers.UsersController
import io.github.bayang.jelu.dto.CreateUserDto
import io.github.bayang.jelu.dto.ROLE_INITIAL_SETUP
import io.github.bayang.jelu.dto.UserDto
import io.github.bayang.jelu.errors.JeluAuthenticationException
import io.github.bayang.jelu.service.UserService
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority

/**
 * The setup login (role INITIAL_SETUP) may only create the first user. A browser keeps its
 * session after the setup, so the role must stop working once a user exists.
 */
@SpringBootTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class InitialSetupLoginTest(
    @Autowired private val usersController: UsersController,
    @Autowired private val userService: UserService,
) {
    private lateinit var existing: UserDto

    @BeforeAll
    fun setupUser() {
        existing = userService.save(CreateUserDto(login = "setupdoneuser", password = "1234", admin = true))
    }

    @AfterAll
    fun tearDown() {
        userService.findAll(null).filter { it.login in listOf("setupdoneuser", "latecomer") }.forEach {
            userService.deleteUser(it.id!!)
        }
    }

    @Test
    fun setupLoginCannotCreateUsersOnceSetupIsDone() {
        val setupLogin =
            UsernamePasswordAuthenticationToken("setup", null, listOf(SimpleGrantedAuthority(ROLE_INITIAL_SETUP)))
        Assertions.assertThrows(JeluAuthenticationException::class.java) {
            usersController.saveUser(
                CreateUserDto(login = "latecomer", password = "1234", admin = true),
                setupLogin,
                MockHttpServletRequest(),
            )
        }
        Assertions.assertTrue(userService.findAll(null).none { it.login == "latecomer" })
    }
}
