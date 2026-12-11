package com.bibliotecayt.data

import java.util.Calendar

/** Próximo 7 de mayo a las 00:00 (hora local) estrictamente posterior a [now]. */
fun nextMay7At(now: Long, cal: Calendar = Calendar.getInstance()): Long {
    cal.timeInMillis = now
    cal.set(cal.get(Calendar.YEAR), Calendar.MAY, 7, 0, 0, 0)
    cal.set(Calendar.MILLISECOND, 0)
    if (cal.timeInMillis <= now) cal.add(Calendar.YEAR, 1)
    return cal.timeInMillis
}
