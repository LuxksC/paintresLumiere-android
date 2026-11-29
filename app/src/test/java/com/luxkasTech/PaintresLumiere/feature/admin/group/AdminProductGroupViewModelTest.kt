package com.luxkasTech.PaintresLumiere.feature.admin.group

import androidx.lifecycle.SavedStateHandle
import com.luxkasTech.PaintresLumiere.core.messages.ToastType
import com.luxkasTech.PaintresLumiere.core.network.ApiError
import com.luxkasTech.PaintresLumiere.testing.FakeAdminProductRepository
import com.luxkasTech.PaintresLumiere.testing.FakeMessagesService
import com.luxkasTech.PaintresLumiere.testing.FakeProductRepository
import com.luxkasTech.PaintresLumiere.testing.MainDispatcherRule
import com.luxkasTech.PaintresLumiere.testing.testVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class AdminProductGroupViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val products = FakeProductRepository().apply {
        variants = Result.success(listOf(testVariant("v1"), testVariant("v2")))
    }
    private val admin = FakeAdminProductRepository()
    private val messages = FakeMessagesService()
    private val vm by lazy { AdminProductGroupViewModel(SavedStateHandle(mapOf("sku" to "LUNA")), products, admin, messages) }

    @Test
    fun `lists the SKU variants`() {
        assertEquals(listOf("v1", "v2"), vm.state.value.variants.map { it.id })
    }

    @Test
    fun `deleting the last variant leaves the group empty instead of an error`() {
        products.variants = Result.success(listOf(testVariant("v1")))
        vm.requestDelete(vm.state.value.variants.single())
        // The API answers 404 for a SKU with no variants left.
        products.variants = Result.failure(ApiError.Http(404, "No products found for the given SKU"))
        vm.confirmDelete()
        assertTrue(vm.state.value.variants.isEmpty())
        assertNull(vm.state.value.error)
    }

    @Test
    fun `a load failure shows the error and a toast`() {
        products.variants = Result.failure(ApiError.Network(IOException()))
        assertNotNull(vm.state.value.error)
        assertEquals(ToastType.Error, messages.shown.single().type)
    }

    @Test
    fun `delete needs confirmation and then reloads`() {
        vm.requestDelete(vm.state.value.variants.first())
        assertTrue(admin.deleted.isEmpty())
        vm.confirmDelete()
        assertEquals(listOf("v1"), admin.deleted)
        assertNull(vm.state.value.pendingDelete)
        assertEquals(2, products.variantRequests.size)
    }
}
