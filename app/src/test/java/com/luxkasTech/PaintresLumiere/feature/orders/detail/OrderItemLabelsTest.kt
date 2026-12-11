package com.luxkasTech.PaintresLumiere.feature.orders.detail

import com.luxkasTech.PaintresLumiere.data.order.OrderItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class OrderItemLabelsTest {

    private fun item(discountRate: String) = OrderItem(
        id = "1",
        productName = "Luna",
        unitPrice = BigDecimal("49.90"),
        discountRate = BigDecimal(discountRate),
        quantity = 4,
        lineTotal = BigDecimal("169.66"),
    )

    @Test
    fun `discount reads like the catalog's price tag`() {
        assertEquals("-15%", item("0.15").discountPercentLabel)
        assertEquals("-12%", item("0.125").discountPercentLabel)
    }

    @Test
    fun `no discount, no label`() {
        assertNull(item("0").discountPercentLabel)
    }
}
