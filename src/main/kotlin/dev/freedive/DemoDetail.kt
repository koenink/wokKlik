package dev.freedive

internal fun Item.detailText(message: (Int) -> String): String? = when (this) {
    Item(1, "Tide") -> message(R.string.tide_detail)
    Item(2, "Reef") -> message(R.string.reef_detail)
    else -> null
}

internal fun Item.verifiesDetail(text: CharSequence, visible: Boolean, message: (Int) -> String): Boolean =
    visible && detailText(message) == text.toString()
