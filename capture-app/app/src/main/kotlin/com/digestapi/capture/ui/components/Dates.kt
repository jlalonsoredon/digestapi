package com.digestapi.capture.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.digestapi.capture.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Día y hora; hoy y ayer, con esas palabras. */
@Composable
fun dateOf(instant: Instant): String {
    val moment = instant.atZone(ZoneId.systemDefault())
    val time = TIME.format(moment)
    return when (moment.toLocalDate()) {
        LocalDate.now() -> stringResource(R.string.today_at, time)
        LocalDate.now().minusDays(1) -> stringResource(R.string.yesterday_at, time)
        else -> DATE.format(moment)
    }
}

/** Lo mismo, dentro de una frase: «hoy, 9:15» o «el 12 de noviembre, 9:15». */
@Composable
fun momentOf(instant: Instant): String {
    val date = dateOf(instant)
    val recent = !instant.atZone(ZoneId.systemDefault()).toLocalDate().isBefore(LocalDate.now().minusDays(1))
    return if (recent) date.replaceFirstChar { it.lowercase(SPANISH) } else stringResource(R.string.on_day, date)
}

/** Día con su año, sin hora. */
fun dayOf(instant: Instant): String = DAY.format(instant.atZone(ZoneId.systemDefault()))

/** Con el punto de los miles. */
fun numberOf(number: Int): String = String.format(SPANISH, "%,d", number)

private val SPANISH = Locale.forLanguageTag("es")
private val TIME = DateTimeFormatter.ofPattern("H:mm", SPANISH)
private val DAY = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' uuuu", SPANISH)
private val DATE = DateTimeFormatter.ofPattern("d 'de' MMMM, H:mm", SPANISH)
