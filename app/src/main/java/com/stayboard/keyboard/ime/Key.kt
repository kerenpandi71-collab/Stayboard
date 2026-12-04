package com.stayboard.keyboard.ime

class Key(
    val code: Int,
    val label: String,
    val output: String = label,
    val shiftedLabel: String = label,
    val shiftedOutput: String = output,
    val weight: Float = 1f,
    val alt: String? = null,
)
