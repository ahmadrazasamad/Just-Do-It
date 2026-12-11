package com.justdoit.app.data.db

import androidx.room.TypeConverter
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Due dates are stored as text `2026-12-11` and due times as text `14:30` (24-hour, local time).
 * Text in this fixed format sorts in date and time order, and never shifts with time zones.
 */
object Converters {
    private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    @TypeConverter
    @JvmStatic
    fun dateToText(date: LocalDate?): String? = date?.toString() // ISO: 2026-12-11

    @TypeConverter
    @JvmStatic
    fun textToDate(text: String?): LocalDate? = text?.let(LocalDate::parse)

    @TypeConverter
    @JvmStatic
    fun timeToText(time: LocalTime?): String? = time?.format(TIME_FORMAT)

    @TypeConverter
    @JvmStatic
    fun textToTime(text: String?): LocalTime? = text?.let { LocalTime.parse(it, TIME_FORMAT) }
}
