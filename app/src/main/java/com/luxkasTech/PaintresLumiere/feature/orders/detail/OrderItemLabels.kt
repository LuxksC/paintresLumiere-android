package com.luxkasTech.PaintresLumiere.feature.orders.detail

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.luxkasTech.PaintresLumiere.data.order.OrderItem
import com.luxkasTech.PaintresLumiere.data.product.ProductColor
import java.math.RoundingMode

/**
 * The snapshot keeps the color's raw API value: show its label, or the raw value itself for a color
 * this app doesn't know yet (better than "unknown" on what was actually bought).
 */
@Composable
internal fun OrderItem.colorLabel(): String? {
    val raw = productColor?.takeIf { it.isNotBlank() } ?: return null
    return ProductColor.entries.firstOrNull { it.raw == raw }?.let { stringResource(it.labelRes) } ?: raw
}

/** e.g. `-15%` for a 0.15 discount rate, like the catalog's price tag; null without a discount. */
internal val OrderItem.discountPercentLabel: String?
    get() = discountRate.takeIf { it.signum() > 0 }
        ?.let { "-${it.movePointRight(2).setScale(0, RoundingMode.DOWN).toPlainString()}%" }
