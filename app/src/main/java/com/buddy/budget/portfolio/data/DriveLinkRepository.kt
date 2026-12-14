package com.buddy.budget.portfolio.data

import com.google.gson.Gson
import java.io.File

/** The Drive folder that holds carteira.db and when it was last synced. */
data class DriveLink(
    val folderId: String = "",
    /** ISO date and time of the last sync that worked, even if nothing had changed. */
    val syncedAt: String = "",
)

/** Keeps the [DriveLink] in a [file] of its own, apart from the settings, so it never enters a backup. */
class DriveLinkRepository(private val file: File) {

    private val gson = Gson()

    fun load(): DriveLink = runCatching { gson.fromJson(file.readText(), DriveLink::class.java) }.getOrNull() ?: DriveLink()

    fun save(link: DriveLink) = file.writeText(gson.toJson(link))
}
