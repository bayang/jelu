package io.github.bayang.jelu.controllers

import io.github.bayang.jelu.config.JeluProperties
import io.github.bayang.jelu.dao.ReadingEventType
import io.github.bayang.jelu.dto.CreateReadingEventDto
import io.github.bayang.jelu.dto.JeluUser
import io.github.bayang.jelu.dto.MonthStatsCentsDto
import io.github.bayang.jelu.dto.MonthStatsDto
import io.github.bayang.jelu.dto.ReadingEventDto
import io.github.bayang.jelu.dto.ReadingEventStatsDto
import io.github.bayang.jelu.dto.UpdateReadingEventDto
import io.github.bayang.jelu.dto.YearStatsCentsDto
import io.github.bayang.jelu.dto.YearStatsDto
import io.github.bayang.jelu.dto.assertIsJeluUser
import io.github.bayang.jelu.service.ReadingEventService
import io.github.oshai.kotlinlogging.KotlinLogging
import io.swagger.v3.oas.annotations.responses.ApiResponse
import jakarta.validation.Valid
import org.springdoc.core.annotations.ParameterObject
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort
import org.springframework.data.web.PageableDefault
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDate
import java.util.UUID

private val logger = KotlinLogging.logger {}

@RestController
@RequestMapping("/api/v1")
class ReadingEventsController(
    private val repository: ReadingEventService,
    private val properties: JeluProperties,
) {
    @GetMapping(path = ["/reading-events"])
    fun readingEvents(
        @RequestParam(name = "eventTypes", required = false) eventTypes: List<ReadingEventType>?,
        @RequestParam(name = "userId", required = false) userId: UUID?,
        @RequestParam(name = "bookId", required = false) bookId: UUID?,
        @RequestParam(name = "startedAfter", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        startedAfter: LocalDate?,
        @RequestParam(name = "startedBefore", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        startedBefore: LocalDate?,
        @RequestParam(name = "endedAfter", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        endedAfter: LocalDate?,
        @RequestParam(name = "endedBefore", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        endedBefore: LocalDate?,
        @RequestParam(name = "withoutDate", required = false, defaultValue = "false") withoutDate: Boolean,
        @PageableDefault(page = 0, size = 20, direction = Sort.Direction.DESC, sort = ["modificationDate"]) @ParameterObject pageable:
            Pageable,
    ): Page<ReadingEventDto> =
        repository.findAll(eventTypes, userId, bookId, startedAfter, startedBefore, endedAfter, endedBefore, withoutDate, pageable)

    @GetMapping(path = ["/reading-events/me"])
    fun myReadingEvents(
        @RequestParam(name = "eventTypes", required = false) eventTypes: List<ReadingEventType>?,
        @RequestParam(name = "bookId", required = false) bookId: UUID?,
        @RequestParam(name = "startedAfter", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        startedAfter: LocalDate?,
        @RequestParam(name = "startedBefore", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        startedBefore: LocalDate?,
        @RequestParam(name = "endedAfter", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        endedAfter: LocalDate?,
        @RequestParam(name = "endedBefore", required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        endedBefore: LocalDate?,
        @RequestParam(name = "withoutDate", required = false, defaultValue = "false") withoutDate: Boolean,
        @PageableDefault(page = 0, size = 20, direction = Sort.Direction.DESC, sort = ["modificationDate"]) @ParameterObject pageable:
            Pageable,
        principal: Authentication,
    ): Page<ReadingEventDto> {
        assertIsJeluUser(principal.principal)
        return repository.findAll(
            eventTypes,
            (principal.principal as JeluUser).user.id,
            bookId,
            startedAfter,
            startedBefore,
            endedAfter,
            endedBefore,
            withoutDate,
            pageable,
        )
    }

    @PostMapping(path = ["/reading-events"])
    fun saveReadingEvent(
        @RequestBody @Valid
        event: CreateReadingEventDto,
        principal: Authentication,
    ): ReadingEventDto {
        logger.debug { "event creation request for ${principal.name}" }
        assertIsJeluUser(principal.principal)
        return repository.save(event, (principal.principal as JeluUser).user)
    }

    @PutMapping(path = ["/reading-events/{id}"])
    fun updateReadingEvent(
        @PathVariable("id")
        readingEventId: UUID,
        @RequestBody
        @Valid
        readingEvent: UpdateReadingEventDto,
        principal: Authentication,
    ): ReadingEventDto = repository.updateReadingEvent(readingEventId, readingEvent, (principal.principal as JeluUser).user)

    @ApiResponse(responseCode = "204", description = "Deleted the reading event")
    @DeleteMapping(path = ["/reading-events/{id}"])
    fun deleteEventById(
        @PathVariable("id")
        eventId: UUID,
        principal: Authentication,
    ): ResponseEntity<Unit> {
        repository.deleteReadingEventById(eventId, (principal.principal as JeluUser).user)
        return ResponseEntity.noContent().build()
    }

    @GetMapping(path = ["/stats"])
    fun stats(principal: Authentication): ResponseEntity<List<YearStatsDto>> {
        var events: Page<ReadingEventStatsDto>
        var currentPage = 0
        val pageSize = 200
        val yearStats = mutableMapOf<Int?, YearStatsCentsDto>()
        val pricesAlreadyAdded = mutableMapOf<Int?, MutableSet<UUID>>()
        do {
            events =
                repository.findAllForStats(
                    listOf(ReadingEventType.FINISHED, ReadingEventType.DROPPED),
                    (principal.principal as JeluUser).user.id,
                    null,
                    null,
                    null,
                    null,
                    null,
                    withoutDate = false,
                    PageRequest.of(currentPage, pageSize, Sort.by("endDate, asc")),
                )
            currentPage++
            events.forEach {
                val year = it.endDate?.year
                if (yearStats.containsKey(year)) {
                    if (it.eventType == ReadingEventType.DROPPED) {
                        yearStats[year] = yearStats[year]!!.copy(dropped = yearStats[year]!!.dropped + 1)
                    } else if (it.eventType == ReadingEventType.FINISHED) {
                        var price: Long = 0
                        if (it.userBook.id != null) {
                            if (!pricesAlreadyAdded.containsKey(year)) {
                                pricesAlreadyAdded[year] = mutableSetOf()
                            }
                            if (!pricesAlreadyAdded[year]!!.contains(it.userBook.id)) {
                                pricesAlreadyAdded[year]!!.add(it.userBook.id)
                                price = it.priceInCents ?: 0
                            }
                        }
                        yearStats[year] =
                            yearStats[year]!!.copy(
                                finished = yearStats[year]!!.finished + 1,
                                pageCount =
                                    yearStats[year]!!.pageCount + (it.userBook.book.pageCount ?: 0),
                                priceInCents =
                                    yearStats[year]!!.priceInCents + price,
                            )
                    }
                } else {
                    if (it.eventType == ReadingEventType.DROPPED) {
                        yearStats[year] = YearStatsCentsDto(year = year, dropped = 1)
                    } else if (it.eventType == ReadingEventType.FINISHED) {
                        val price = it.priceInCents ?: 0
                        pricesAlreadyAdded[year] = mutableSetOf(it.userBook.id!!)
                        yearStats[year] =
                            YearStatsCentsDto(year = year, finished = 1, pageCount = it.userBook.book.pageCount ?: 0, priceInCents = price)
                    }
                }
            }
        } while (!events.isEmpty)
        return ResponseEntity.ok(yearStats.values.map { it.toYearStatsDto() }.sortedBy { it.year })
    }

    @GetMapping(path = ["/stats/months"])
    fun statsForYear(
        @RequestParam(name = "year", required = true) year: Int?,
        principal: Authentication,
    ): ResponseEntity<List<MonthStatsDto>> {
        var events: Page<ReadingEventStatsDto>
        var currentPage = 0
        val pageSize = 200
        val monthStats = mutableMapOf<Int, MonthStatsCentsDto>()
        val pricesAlreadyAdded = mutableMapOf<Int, MutableSet<UUID>>()
        var low: LocalDate? = null
        var high: LocalDate? = null
        if (year != null) {
            low = LocalDate.ofYearDay(year, 1)
            high = LocalDate.ofYearDay(year + 1, 1)
        }
        val yearKey: Int = year ?: -1
        do {
            events =
                repository.findAllForStats(
                    listOf(ReadingEventType.FINISHED, ReadingEventType.DROPPED),
                    (principal.principal as JeluUser).user.id,
                    null,
                    null,
                    null,
                    low,
                    high,
                    year == null,
                    PageRequest.of(currentPage, pageSize),
                )
            currentPage++
            // FIXME use date filtering in repository method now
            events.forEach {
                val month = it.endDate?.monthValue ?: -1
                if (monthStats.containsKey(month)) {
                    if (it.eventType == ReadingEventType.DROPPED) {
                        monthStats[month] = monthStats[month]!!.copy(dropped = monthStats[month]!!.dropped + 1)
                    } else if (it.eventType == ReadingEventType.FINISHED) {
                        var price: Long = 0
                        if (!pricesAlreadyAdded.containsKey(yearKey)) {
                            pricesAlreadyAdded[yearKey] = mutableSetOf()
                        }
                        if (it.userBook.id != null && !pricesAlreadyAdded[yearKey]!!.contains(it.userBook.id)) {
                            pricesAlreadyAdded[yearKey]!!.add(it.userBook.id)
                            price = it.priceInCents ?: 0
                        }
                        monthStats[month] =
                            monthStats[month]!!.copy(
                                finished = monthStats[month]!!.finished + 1,
                                pageCount =
                                    monthStats[month]!!.pageCount + (it.userBook.book.pageCount ?: 0),
                                priceInCents =
                                    monthStats[month]!!.priceInCents + price,
                            )
                    }
                } else {
                    if (it.eventType == ReadingEventType.DROPPED) {
                        monthStats[month] = MonthStatsCentsDto(year = year, dropped = 1, month = month)
                    } else if (it.eventType == ReadingEventType.FINISHED) {
                        val price = it.priceInCents ?: 0
                        pricesAlreadyAdded[yearKey] = mutableSetOf(it.userBook.id!!)
                        monthStats[month] =
                            MonthStatsCentsDto(
                                year = year,
                                finished = 1,
                                month = month,
                                pageCount = it.userBook.book.pageCount ?: 0,
                                priceInCents = price,
                            )
                    }
                }
            }
        } while (!events.isEmpty)
        return ResponseEntity.ok(monthStats.values.map { it.toMonthStatsDto() }.sortedBy { it.month })
    }

    @ApiResponse(description = "Return a list of years for which there are reading events")
    @GetMapping(path = ["/stats/years"])
    fun years(principal: Authentication): ResponseEntity<List<Int?>> {
        val years =
            repository.findYears(
                listOf(ReadingEventType.FINISHED, ReadingEventType.DROPPED),
                (principal.principal as JeluUser).user.id,
                null,
            )
        return if (years != null && years.isNotEmpty()) {
            ResponseEntity.ok(years.sortedBy { it -> it ?: Int.MAX_VALUE })
        } else {
            ResponseEntity.ok(emptyList())
        }
    }
}
