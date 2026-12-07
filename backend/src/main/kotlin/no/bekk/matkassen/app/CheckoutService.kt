package no.bekk.matkassen.app

import no.bekk.matkassen.domain.CheckoutException
import no.bekk.matkassen.domain.CouponRepository
import no.bekk.matkassen.domain.CustomerRepository
import no.bekk.matkassen.domain.Order
import no.bekk.matkassen.domain.OrderLine
import no.bekk.matkassen.domain.OrderRepository
import no.bekk.matkassen.domain.OrderStatus
import no.bekk.matkassen.domain.ProductRepository
import no.bekk.matkassen.events.OrderEvent
import no.bekk.matkassen.events.OrderEventPublisher
import no.bekk.matkassen.payment.StripeBetaling
import no.bekk.matkassen.pricing.PriceCalculator
import no.bekk.matkassen.pricing.loyaltyPoints

data class CheckoutCommand(
    val customerId: String,
    val items: List<Pair<String, Int>>,
    val paymentMethod: String,
    val shippingMethod: String,
    val coupon: String?,
    val giftWrap: Boolean,
)

/**
 * FACADE
 * Ett enkelt inngangspunkt for å kjøpe og kansellere. Fasaden skjuler at et kjøp består av
 * prising, betaling, lageroppdatering, bonuspoeng og varsler, og at stegene må skje i riktig rekkefølge.
 *
 * Klassen bestemmer bare rekkefølgen. Selve logikken ligger i strategiene og lytterne
 * som sendes inn via konstruktøren, og i StripeBetaling.
 */
class CheckoutService(
    private val customers: CustomerRepository,
    private val products: ProductRepository,
    private val orders: OrderRepository,
    private val couponRepository: CouponRepository,
    private val priceCalculator: PriceCalculator,
    private val events: OrderEventPublisher,
) {

    fun checkout(cmd: CheckoutCommand): Order {
        val customer = customers.find(cmd.customerId) ?: throw CheckoutException("Ukjent kunde")
        val lines = cmd.items.map { (productId, qty) -> toOrderLine(productId, qty) }
        val price = priceCalculator.calculate(customer, lines, cmd.coupon, cmd.shippingMethod, cmd.giftWrap)

        // Ordrenummeret reserveres før betalingen, fordi leverandørene trenger en referanse.
        // Blir betalingen avvist, hopper vi over et nummer.
        val orderId = orders.nextId()
        if (cmd.paymentMethod != "STRIPE") {
            throw CheckoutException("Betalingsmetoden er ikke støttet: ${cmd.paymentMethod}")
        }
        val paymentRef = StripeBetaling.betal(orderId, price.total)

        lines.forEach { products.adjustStock(it.product.id, -it.quantity) }
        cmd.coupon?.let { couponRepository.markUsed(customer.id, it) }
        val points = loyaltyPoints(customer, price.total)
        customers.registerOrder(customer.id, points)

        val order = Order.Builder(orderId, customer)
            .lines(lines)
            .price(price)
            .payment(cmd.paymentMethod, paymentRef)
            .shipping(cmd.shippingMethod)
            .coupon(cmd.coupon)
            .loyaltyPoints(points)
            .build()
        orders.save(order)
        events.publish(OrderEvent.Placed(order))
        return order
    }

    fun cancel(orderId: String): Order {
        val order = orders.find(orderId) ?: throw CheckoutException("Ukjent ordre")
        if (order.status != OrderStatus.PAID) throw CheckoutException("Ordren kan ikke kanselleres")

        StripeBetaling.refunder(order.paymentRef, order.price.total)

        order.lines.forEach { products.adjustStock(it.product.id, it.quantity) }
        customers.adjustPoints(order.customer.id, -order.loyaltyPointsEarned)
        order.cancel()
        orders.updateStatus(order)
        events.publish(OrderEvent.Cancelled(order))
        return order
    }

    private fun toOrderLine(productId: String, qty: Int): OrderLine {
        val product = products.find(productId) ?: throw CheckoutException("Ukjent produkt: $productId")
        if (qty <= 0) throw CheckoutException("Ugyldig antall")
        if (product.stock < qty) throw CheckoutException("Ikke nok på lager: ${product.name}")
        return OrderLine(product, qty)
    }
}
