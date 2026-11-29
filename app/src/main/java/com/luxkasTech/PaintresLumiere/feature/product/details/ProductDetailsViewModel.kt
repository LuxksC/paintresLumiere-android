package com.luxkasTech.PaintresLumiere.feature.product.details

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.luxkasTech.PaintresLumiere.R
import com.luxkasTech.PaintresLumiere.core.common.UiText
import com.luxkasTech.PaintresLumiere.core.messages.MessagesService
import com.luxkasTech.PaintresLumiere.core.messages.ToastType
import com.luxkasTech.PaintresLumiere.core.network.toUiText
import com.luxkasTech.PaintresLumiere.data.cart.CartError
import com.luxkasTech.PaintresLumiere.data.cart.CartRepository
import com.luxkasTech.PaintresLumiere.data.product.ProductColor
import com.luxkasTech.PaintresLumiere.data.product.ProductRepository
import com.luxkasTech.PaintresLumiere.data.product.ProductVariant
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

sealed interface DetailsLoadState {
    data object Loading : DetailsLoadState
    data object Loaded : DetailsLoadState
    data class Failed(val message: UiText) : DetailsLoadState
}

/**
 * Product details state. The backend returns **one row per variant** (same SKU, different color
 * and/or dimensions), so the selectors are derived from the variant list and a color/size pair
 * with no matching variant is never selectable. Same rules as iOS `ProductDetailsViewModel`,
 * except that every color stays selectable (see [enabledColors]).
 */
data class ProductDetailsUiState(
    val sku: String = "",
    val loadState: DetailsLoadState = DetailsLoadState.Loading,
    val variants: List<ProductVariant> = emptyList(),
    val selectedColor: ProductColor? = null,
    val selectedSize: String? = null,
    val quantity: Int = 1,
    /**
     * An add is running, or "Comprar" already added and is leaving for the cart. Further taps are
     * ignored, so a double tap never adds twice (the screen still takes taps during the transition).
     */
    val isAddingToCart: Boolean = false,
) {
    val selectedVariant: ProductVariant?
        get() = variants.firstOrNull { it.color == selectedColor && it.sizeLabel == selectedSize }

    /** Distinct colors in API order; an unknown color is never offered. */
    val availableColors: List<ProductColor>
        get() = variants.map { it.color }.distinct().filter { it != ProductColor.UNKNOWN }

    val availableSizes: List<String>
        get() = variants.map { it.sizeLabel }.distinct()

    /**
     * Every color stays selectable: picking one whose variants don't include the selected size
     * moves the size too (see [ProductDetailsViewModel.selectColor]). Narrowing colors by size as
     * well would make a variant unreachable when its color and size each exist only in it.
     */
    val enabledColors: Set<ProductColor>
        get() = availableColors.toSet()

    /** Sizes that have a variant for the selected color. */
    val enabledSizes: Set<String>
        get() = selectedColor?.let { color -> variants.filter { it.color == color }.map { it.sizeLabel }.toSet() }
            ?: availableSizes.toSet()

    val maxQuantity: Int get() = selectedVariant?.stockQuantity ?: 0

    val canPurchase: Boolean get() = selectedVariant?.status?.isPurchasable == true && maxQuantity > 0

    val hasMultipleColors: Boolean get() = availableColors.size > 1
    val hasMultipleSizes: Boolean get() = availableSizes.size > 1
}

@HiltViewModel
class ProductDetailsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val productRepository: ProductRepository,
    private val cartRepository: CartRepository,
    private val messages: MessagesService,
) : ViewModel() {

    /** One-shot navigation requests for the route. */
    sealed interface Event {
        data object OpenCart : Event
    }

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events: Flow<Event> = _events.receiveAsFlow()

    val sku: String = checkNotNull(savedStateHandle[SKU_ARG]) { "ProductDetails opened without a SKU" }

    private val _state = MutableStateFlow(ProductDetailsUiState(sku = sku))
    val state: StateFlow<ProductDetailsUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun retry() {
        _state.update { it.copy(loadState = DetailsLoadState.Loading) }
        load()
    }

    fun selectColor(color: ProductColor) {
        if (color !in _state.value.enabledColors) return
        _state.update { state ->
            val ofColor = state.variants.filter { it.color == color }
            val size = state.selectedSize?.takeIf { size -> ofColor.any { it.sizeLabel == size } }
                ?: (ofColor.firstOrNull { it.stockQuantity > 0 } ?: ofColor.first()).sizeLabel
            state.copy(selectedColor = color, selectedSize = size).clampQuantity()
        }
    }

    fun selectSize(size: String) {
        if (size !in _state.value.enabledSizes) return
        _state.update { it.copy(selectedSize = size).clampQuantity() }
    }

    fun setQuantity(value: Int) {
        _state.update { it.copy(quantity = value).clampQuantity() }
    }

    /** Adds the selected variant and goes straight to the cart (checkout starts from there). */
    fun buyNow() = addSelectedVariant(openCart = true)

    fun addToCart() = addSelectedVariant(openCart = false)

    private fun addSelectedVariant(openCart: Boolean) {
        val current = _state.value
        val variant = current.selectedVariant
        if (!current.canPurchase || variant == null || current.isAddingToCart) return
        _state.update { it.copy(isAddingToCart = true) }
        viewModelScope.launch {
            var leavingForCart = false
            try {
                // The cart line points at the selected variant row, never at the SKU.
                cartRepository.addItem(variant, current.quantity.coerceAtLeast(1))
                if (openCart) {
                    leavingForCart = true
                    _events.send(Event.OpenCart)
                } else {
                    messages.showAddedToCart(variant.name)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: CartError.InsufficientStock) {
                messages.show(
                    UiText.Resource(R.string.cart_error_stock_title),
                    UiText.Resource(R.string.cart_error_stock_message, e.available),
                    ToastType.Warning,
                )
            } catch (e: Exception) {
                messages.showGenericError()
            } finally {
                // After "Comprar" the guard stays on until the screen is back in front.
                if (!leavingForCart) _state.update { it.copy(isAddingToCart = false) }
            }
        }
    }

    /** The screen is in front again (e.g. back from the cart after "Comprar"). */
    fun onScreenResumed() = _state.update { it.copy(isAddingToCart = false) }

    private fun load() {
        viewModelScope.launch {
            try {
                val variants = productRepository.getProductVariants(sku)
                // Prefer a variant whose color can actually be shown in the selector.
                val initial = variants.firstOrNull { it.color != ProductColor.UNKNOWN } ?: variants.firstOrNull()
                _state.update {
                    it.copy(
                        loadState = DetailsLoadState.Loaded,
                        variants = variants,
                        selectedColor = initial?.color,
                        selectedSize = initial?.sizeLabel,
                        quantity = if ((initial?.stockQuantity ?: 0) > 0) 1 else 0,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loadState = DetailsLoadState.Failed(e.toUiText())) }
                messages.showNetworkError()
            }
        }
    }

    private fun ProductDetailsUiState.clampQuantity(): ProductDetailsUiState {
        val stock = selectedVariant?.stockQuantity ?: 0
        return copy(quantity = if (stock <= 0) 0 else quantity.coerceIn(1, stock))
    }

    companion object {
        /** Must match the property name of `ProductDetailsDestination`. */
        const val SKU_ARG = "sku"
    }
}
