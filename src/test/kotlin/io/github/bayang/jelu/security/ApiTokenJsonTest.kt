package io.github.bayang.jelu.security

import io.github.bayang.jelu.dto.ApiTokenDto
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import tools.jackson.databind.json.JsonMapper
import java.time.Instant
import java.util.UUID

/**
 * The web UI reads and writes a token's state as "isActive"; the API must send it under that name.
 */
@SpringBootTest
class ApiTokenJsonTest(
    @Autowired private val jsonMapper: JsonMapper,
) {
    @Test
    fun tokenStateIsSentAsIsActive() {
        val dto =
            ApiTokenDto(
                id = UUID.randomUUID(),
                userId = UUID.randomUUID(),
                name = "t",
                scopes = listOf("books:read"),
                createdAt = Instant.now(),
                lastUsedAt = null,
                usageCount = 0,
                expiresAt = null,
                isActive = true,
            )
        val json = jsonMapper.writeValueAsString(dto)
        Assertions.assertTrue(json.contains("\"isActive\":true"), json)
        Assertions.assertFalse(json.contains("\"active\""), json)
    }
}
