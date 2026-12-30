package com.muri.carlog.core

import kotlinx.serialization.Serializable

/**
 * One code from a control unit's fault memory, read with UDS service 19 02 (ISO 14229): beside
 * the code the unit keeps a status byte that tells whether the fault is active now, was confirmed,
 * is pending or happened since the codes were last cleared. Also maker codes (P1xxx, Uxxxx).
 */
@Serializable
data class UdsDtc(
    /** "Motor", "Menjalnik": Slovenian key, translated on screen. */
    val unit: String,
    val code: String,
    /** Third byte of the UDS code: kind of failure (e.g. 0x1C circuit voltage out of range). */
    val failureType: Int = 0,
    val status: Int,
) {
    val active: Boolean get() = status and 0x01 != 0
    val thisDrive: Boolean get() = status and 0x02 != 0
    val pending: Boolean get() = status and 0x04 != 0
    val confirmed: Boolean get() = status and 0x08 != 0
    val sinceCleared: Boolean get() = status and 0x20 != 0
    val warningLight: Boolean get() = status and 0x80 != 0

    /** Which of the four groups the code belongs to. */
    val kind: Kind
        get() = when {
            active || thisDrive -> Kind.ACTIVE
            confirmed -> Kind.STORED
            pending -> Kind.PENDING
            else -> Kind.HISTORY
        }

    enum class Kind(private val sl: String, val status: Status) {
        ACTIVE(N("aktivna zdaj"), Status.OVERDUE),
        STORED(N("shranjena, zdaj ni aktivna"), Status.CHECK),
        PENDING(N("čakajoča"), Status.DUE_SOON),
        HISTORY(N("zgodovina: od brisanja že javljena"), Status.UNKNOWN);

        val label: String get() = tr(sl)
    }

    /** "P0133" or "P0133-1C" when the unit names the kind of failure. */
    val fullCode: String get() = if (failureType != 0) "%s-%02X".format(code, failureType) else code
}

object ObdUds {
    /** Engine and gearbox units on 11 bit CAN: request header and the unit's name. */
    val units = listOf("7E0" to N("Motor"), "7E1" to N("Menjalnik"))

    /**
     * Codes in a "59 02 <mask> (DTC DTC DTC status)…" answer; null when the unit did not answer
     * with UDS (no unit at that address, or it only speaks the older OBD services).
     */
    fun parse(lines: List<String>, unit: String): List<UdsDtc>? {
        if (ObdParse.isError(lines)) return null
        val msg = ObdParse.messages(lines).firstOrNull { it.startsWith("5902") && it.length % 2 == 0 } ?: return null
        val data = ObdParse.bytes(msg.substring(4)).map { it.toInt() and 0xFF }.drop(1)
        return data.chunked(4).filter { it.size == 4 }.mapNotNull { r ->
            val status = r[3]
            // Only codes that failed at some point; "test not completed" alone is not a fault.
            if (status and 0x2F == 0 || (r[0] == 0 && r[1] == 0)) return@mapNotNull null
            UdsDtc(unit, ObdParse.dtc("%02X%02X".format(r[0], r[1])), r[2], status)
        }.distinctBy { it.fullCode }
    }

    /** One finding per unit: codes that the standard OBD reading did not show. */
    fun findings(report: ObdReport): List<ObdFinding> {
        val known = report.allCodes.map { it.code }.toSet()
        return report.udsCodes.filter { it.code !in known }.groupBy { it.unit }.map { (unit, codes) ->
            val worst = codes.minOf { it.kind.status.rank }
            val status = when {
                worst <= Status.CHECK.rank -> Status.CHECK
                else -> Status.UNKNOWN
            }
            ObdFinding(
                status, tr("Dodatne kode v pomnilniku enote {0}: {1}", tr(unit), codes.size),
                codes.joinToString("; ") { "${it.fullCode} (${it.kind.label})" } + ". " +
                    tr("Teh kod standardno branje ne pokaže: so kode proizvajalca ali starejše napake, ki si jih enota še zapomni. Opisi kod proizvajalca niso na voljo; pomen pove servis za to znamko."),
            )
        }
    }
}
