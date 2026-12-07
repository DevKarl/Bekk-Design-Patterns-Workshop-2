package no.bekk.matkassen.web

import no.bekk.matkassen.app.CheckoutCommand
import no.bekk.matkassen.app.CheckoutService
import no.bekk.matkassen.domain.CheckoutException
import no.bekk.matkassen.domain.Order

data class ApiResponse(val status: Int, val body: String)

/**
 * Tynt lag mellom HTTP og fasaden.
 * Leser parametere fra forespørselen, gjør dem om til en typet kommando og lar
 * CheckoutService gjøre jobben. Forretningsfeil (CheckoutException) blir til 400 Bad Request.
 */
class CheckoutController(private val service: CheckoutService) {

    fun checkout(params: Map<String, String?>): ApiResponse = respond {
        val order = service.checkout(parseCheckout(params))
        receiptJson(order)
    }

    fun cancel(orderId: String?): ApiResponse = respond {
        val id = orderId?.takeIf { it.isNotEmpty() } ?: throw CheckoutException("orderId mangler")
        val order = service.cancel(id)
        "{\"status\":\"OK\",\"orderId\":${Json.string(order.id)},\"refunded\":${Json.money(order.price.total)}}"
    }

    private fun parseCheckout(params: Map<String, String?>): CheckoutCommand {
        fun required(key: String) = params[key]?.takeIf { it.isNotEmpty() } ?: throw CheckoutException("$key mangler")

        val customerId = required("customerId")
        val items = required("items")
        val payment = required("payment")
        val shipping = required("shipping")
        return CheckoutCommand(
            customerId = customerId,
            items = items.split(",").map { part ->
                val bits = part.trim().split(":")
                bits[0] to (bits.getOrNull(1)?.toIntOrNull() ?: 0)
            },
            paymentMethod = payment,
            shippingMethod = shipping,
            coupon = params["coupon"]?.takeIf { it.isNotEmpty() },
            giftWrap = params["giftWrap"] == "true",
        )
    }

    private fun receiptJson(order: Order): String {
        val p = order.price
        return "{\"status\":\"OK\",\"orderId\":${Json.string(order.id)},\"subtotal\":${Json.money(p.subtotal)}," +
            "\"discount\":${Json.money(p.discount)},\"shipping\":${Json.money(p.shipping)},\"giftWrap\":${Json.money(p.giftWrap)}," +
            "\"total\":${Json.money(p.total)},\"mva\":${Json.money(p.mva)},\"loyaltyPoints\":${order.loyaltyPointsEarned}}"
    }

    private fun respond(block: () -> String): ApiResponse = try {
        ApiResponse(200, block())
    } catch (e: CheckoutException) {
        ApiResponse(400, "{\"status\":\"ERROR\",\"message\":${Json.string(e.message)}}")
    }
}
