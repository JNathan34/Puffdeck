package com.henriquesebastiao.downtify.ui.common

/** Accept pasted handles while keeping username fields and server values bare. */
internal fun String.bareUsername(): String = trim().trimStart('@').trimStart()

/** Display a username as a handle outside editable fields. */
internal fun String.asHandle(): String = bareUsername().let { if (it.isEmpty()) "" else "@$it" }
