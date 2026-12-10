package com.luxkasTech.PaintresLumiere.feature.orders

import com.luxkasTech.PaintresLumiere.core.network.ApiError
import com.luxkasTech.PaintresLumiere.core.network.Page
import com.luxkasTech.PaintresLumiere.testing.FakeMessagesService
import com.luxkasTech.PaintresLumiere.testing.FakeOrderRepository
import com.luxkasTech.PaintresLumiere.testing.MainDispatcherRule
import com.luxkasTech.PaintresLumiere.testing.testOrderSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class OrdersViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeOrderRepository()
    private val messages = FakeMessagesService()

    @Test
    fun `loads the first page and then the next one`() {
        repository.pages = mapOf(
            null to Result.success(Page(listOf(testOrderSummary("1")), nextCursor = "c2")),
            "c2" to Result.success(Page(listOf(testOrderSummary("2")), nextCursor = null)),
        )
        val vm = OrdersViewModel(repository, messages)
        assertEquals(listOf("1"), vm.state.value.orders.map { it.id })
        vm.loadMore()
        assertEquals(listOf("1", "2"), vm.state.value.orders.map { it.id })
        assertNull(vm.state.value.nextCursor)
        assertFalse(vm.state.value.canLoadMore)
        vm.loadMore()
        assertEquals(listOf(null, "c2"), repository.pageRequests)
    }

    @Test
    fun `error then retry`() {
        repository.pages = mapOf(null to Result.failure(ApiError.Network(IOException())))
        val vm = OrdersViewModel(repository, messages)
        assertNotNull(vm.state.value.error)
        assertEquals(1, messages.shown.size)
        repository.pages = mapOf(null to Result.success(Page(listOf(testOrderSummary("1")))))
        vm.retry()
        assertEquals(1, vm.state.value.orders.size)
        assertNull(vm.state.value.error)
    }

    @Test
    fun `a missing orders endpoint shows the empty state, not an error`() {
        repository.pages = mapOf(null to Result.failure(ApiError.Http(404, "Not Found")))
        val vm = OrdersViewModel(repository, messages)
        assertTrue(vm.state.value.orders.isEmpty())
        assertNull(vm.state.value.error)
        assertFalse(vm.state.value.isLoading)
        assertTrue(messages.shown.isEmpty())
    }

    @Test
    fun `a failed refresh keeps the list and shows a toast`() {
        repository.pages = mapOf(null to Result.success(Page(listOf(testOrderSummary("1")))))
        val vm = OrdersViewModel(repository, messages)
        repository.pages = mapOf(null to Result.failure(ApiError.Network(IOException())))
        vm.refresh()
        assertEquals(listOf("1"), vm.state.value.orders.map { it.id })
        assertFalse(vm.state.value.isRefreshing)
        assertEquals(1, messages.shown.size)
    }

    @Test
    fun `a failed next page shows a toast and can be retried without repeating orders`() {
        repository.pages = mapOf(
            null to Result.success(Page(listOf(testOrderSummary("1"), testOrderSummary("2")), nextCursor = "c2")),
            "c2" to Result.failure(ApiError.Network(IOException())),
        )
        val vm = OrdersViewModel(repository, messages)
        vm.loadMore()
        assertTrue(vm.state.value.loadMoreFailed)
        assertEquals("c2", vm.state.value.nextCursor)
        assertEquals(1, messages.shown.size)

        repository.pages += "c2" to Result.success(Page(listOf(testOrderSummary("2"), testOrderSummary("3"))))
        vm.loadMore()
        assertFalse(vm.state.value.loadMoreFailed)
        assertEquals(listOf("1", "2", "3"), vm.state.value.orders.map { it.id })
    }
}
