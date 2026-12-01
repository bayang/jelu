package io.github.bayang.jelu.service

import io.github.bayang.jelu.dao.BookQuoteRepository
import io.github.bayang.jelu.dao.Visibility
import io.github.bayang.jelu.dto.BookQuoteDto
import io.github.bayang.jelu.dto.CreateBookQuoteDto
import io.github.bayang.jelu.dto.UpdateBookQuoteDto
import io.github.bayang.jelu.dto.UserDto
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Component
class BookQuoteService(
    private val bookQuoteRepository: BookQuoteRepository,
) {
    @Transactional
    fun save(
        bookQuoteDto: CreateBookQuoteDto,
        user: UserDto,
    ): BookQuoteDto = bookQuoteRepository.save(bookQuoteDto, user).toBookQuoteDto()

    @Transactional
    fun findById(bookQuoteId: UUID): BookQuoteDto = bookQuoteRepository.findById(bookQuoteId).toBookQuoteDto()

    @Transactional
    fun find(
        userId: UUID?,
        bookId: UUID?,
        visibility: Visibility?,
        pageable: Pageable,
    ): Page<BookQuoteDto> = bookQuoteRepository.find(userId, bookId, visibility, pageable).map { it.toBookQuoteDto() }

    @Transactional
    fun update(
        bookQuoteId: UUID,
        updateBookQuoteDto: UpdateBookQuoteDto,
        user: UserDto,
    ): BookQuoteDto = bookQuoteRepository.update(bookQuoteId, updateBookQuoteDto, user).toBookQuoteDto()

    @Transactional
    fun delete(
        bookQuoteId: UUID,
        user: UserDto,
    ) = bookQuoteRepository.delete(bookQuoteId, user)
}
