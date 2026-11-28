package com.eclipsevault.ficshelf.source

private val urlInShare = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

internal fun workFromSharedText(text: String): WorkReference? {
    val bounded = text.take(16_384)
    return WorkReference.parse(bounded) ?: urlInShare.findAll(bounded).firstNotNullOfOrNull {
        WorkReference.parse(it.value.trimEnd(')', ']', '}', '.', ',', ';', '!'))
    }
}
