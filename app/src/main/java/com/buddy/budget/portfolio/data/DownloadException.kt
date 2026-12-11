package com.buddy.budget.portfolio.data

/** Data that a calculation cannot go on without could not be downloaded. The message says what, from where and why. */
class DownloadException(message: String, cause: Throwable) : Exception(message, cause)

/** The message of an error this app raised, or the type and message of any other (e.g. "UnknownHostException: ..."). */
fun Throwable.describe(): String =
    if (this is IllegalStateException && message != null) message!! else listOfNotNull(javaClass.simpleName, message).joinToString(": ")
