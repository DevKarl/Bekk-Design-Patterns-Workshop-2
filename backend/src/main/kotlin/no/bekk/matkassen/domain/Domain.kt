package no.bekk.matkassen.domain

/** Forretningsfeil som skal vises til brukeren, for eksempel «Ukjent kupong». Blir til 400 Bad Request. */
class CheckoutException(message: String) : RuntimeException(message)

enum class CustomerType { PRIVATE, STUDENT, PREMIUM, BUSINESS }

data class Product(
    val id: String,
    val name: String,
    val category: String,
    val price: Double,
    val weightGrams: Int,
    val stock: Int,
)

data class Customer(
    val id: String,
    val name: String,
    val type: CustomerType,
    val email: String,
    val phone: String?,
    val wantsSms: Boolean,
    val points: Int,
    val orderCount: Int,
)

/** En ordrelinje husker prisen på kjøpstidspunktet, selv om produktprisen endres senere. */
data class OrderLine(val product: Product, val quantity: Int, val unitPrice: Double = product.price) {
    val total: Double get() = unitPrice * quantity
    val weightGrams: Int get() = product.weightGrams * quantity
}

enum class OrderStatus { PAID, CANCELLED }

data class PriceBreakdown(
    val subtotal: Double,
    val discount: Double,
    val shipping: Double,
    val giftWrap: Double,
    val total: Double,
    val mva: Double,
)

/**
 * BUILDER
 * Ordren bygges opp gjennom flere steg i checkout: linjer, pris, betaling og bonus.
 * Builderen samler stegene og sjekker at alt er på plass før ordren opprettes.
 */
class Order private constructor(
    val id: String,
    val customer: Customer,
    val lines: List<OrderLine>,
    val price: PriceBreakdown,
    val paymentMethod: String,
    val paymentRef: String,
    val shippingMethod: String,
    val coupon: String?,
    val loyaltyPointsEarned: Int,
    status: OrderStatus,
) {
    var status: OrderStatus = status
        private set

    fun cancel() {
        if (status != OrderStatus.PAID) throw CheckoutException("Ordren kan ikke kanselleres")
        status = OrderStatus.CANCELLED
    }

    class Builder(private val id: String, private val customer: Customer) {
        private var lines: List<OrderLine> = emptyList()
        private var price: PriceBreakdown? = null
        private var paymentMethod: String? = null
        private var paymentRef: String? = null
        private var shippingMethod: String? = null
        private var coupon: String? = null
        private var loyaltyPoints = 0
        private var status = OrderStatus.PAID

        fun lines(lines: List<OrderLine>) = apply { this.lines = lines }
        fun price(price: PriceBreakdown) = apply { this.price = price }
        fun payment(method: String, ref: String) = apply { paymentMethod = method; paymentRef = ref }
        fun shipping(method: String) = apply { shippingMethod = method }
        fun coupon(code: String?) = apply { coupon = code }
        fun loyaltyPoints(points: Int) = apply { loyaltyPoints = points }
        fun status(status: OrderStatus) = apply { this.status = status }

        fun build(): Order {
            require(lines.isNotEmpty()) { "En ordre må ha minst én linje" }
            return Order(
                id = id,
                customer = customer,
                lines = lines,
                price = requireNotNull(price) { "Pris mangler" },
                paymentMethod = requireNotNull(paymentMethod) { "Betaling mangler" },
                paymentRef = requireNotNull(paymentRef),
                shippingMethod = requireNotNull(shippingMethod) { "Fraktmetode mangler" },
                coupon = coupon,
                loyaltyPointsEarned = loyaltyPoints,
                status = status,
            )
        }
    }
}

// =====================================================================================
//  Repository-interfacene. Forretningslogikken kjenner bare disse, ikke databasen.
// =====================================================================================
interface ProductRepository {
    fun find(id: String): Product?
    fun findAll(): List<Product>
    fun adjustStock(id: String, delta: Int)
}

interface CustomerRepository {
    fun find(id: String): Customer?
    fun findAll(): List<Customer>
    fun registerOrder(id: String, pointsEarned: Int)
    fun adjustPoints(id: String, delta: Int)
}

interface OrderRepository {
    fun nextId(): String
    fun save(order: Order)
    fun updateStatus(order: Order)
    fun find(id: String): Order?
    fun findByCustomer(customerId: String): List<Order>
}

interface CouponRepository {
    fun isUsed(customerId: String, code: String): Boolean
    fun markUsed(customerId: String, code: String)
}
