package no.bekk.matkassen.pricing

import no.bekk.matkassen.domain.CheckoutException
import no.bekk.matkassen.domain.Customer
import no.bekk.matkassen.domain.CustomerType
import no.bekk.matkassen.domain.CouponRepository
import no.bekk.matkassen.domain.OrderLine
import no.bekk.matkassen.domain.PriceBreakdown

// =====================================================================================
//  STRATEGY 1: kunderabatt per kundetype
//  En ny kundetype krever bare én ny linje i mappet, ikke en ny gren i en if/else-kjede.
// =====================================================================================
fun interface CustomerDiscount {
    fun discount(subtotal: Double): Double
}

val customerDiscounts: Map<CustomerType, CustomerDiscount> = mapOf(
    CustomerType.PRIVATE to CustomerDiscount { 0.0 },
    CustomerType.STUDENT to CustomerDiscount { it * 0.10 },
    CustomerType.PREMIUM to CustomerDiscount { if (it >= 500) it * 0.15 else it * 0.05 },
    CustomerType.BUSINESS to CustomerDiscount { if (it >= 1000) it * 0.20 else 0.0 },
)

// =====================================================================================
//  STRATEGY 2: frakt per fraktmetode
// =====================================================================================
fun interface ShippingStrategy {
    fun price(weightGrams: Int): Double
}

object Posten : ShippingStrategy {
    override fun price(weightGrams: Int) = when {
        weightGrams <= 2000 -> 79.0
        weightGrams <= 10000 -> 129.0
        else -> 199.0
    }
}

object Helthjem : ShippingStrategy {
    // 69 kr + 10 kr per påbegynte kilo over 5 kg
    override fun price(weightGrams: Int): Double {
        val overweightKg = if (weightGrams > 5000) Math.ceil((weightGrams - 5000) / 1000.0) else 0.0
        return 69.0 + overweightKg * 10
    }
}

val shippingStrategies: Map<String, ShippingStrategy> = mapOf(
    "POSTEN" to Posten,
    "HELTHJEM" to Helthjem,
    "PICKUP" to ShippingStrategy { 0.0 },
)

// =====================================================================================
//  STRATEGY 3: kuponger
//  Hver kupong har sine egne regler: når den gjelder, og hva den gir.
// =====================================================================================
data class CouponContext(val customer: Customer, val subtotal: Double, val customerDiscount: Double)
data class CouponEffect(val extraDiscount: Double = 0.0, val freeShipping: Boolean = false)

fun interface Coupon {
    fun apply(ctx: CouponContext): CouponEffect
}

val coupons: Map<String, Coupon> = mapOf(
    "SOMMER25" to Coupon { ctx ->
        if (ctx.customer.type == CustomerType.STUDENT) {
            throw CheckoutException("Kupongen kan ikke kombineres med studentrabatt")
        }
        CouponEffect(extraDiscount = minOf((ctx.subtotal - ctx.customerDiscount) * 0.25, 200.0))
    },
    "VELKOMMEN" to Coupon { ctx ->
        if (ctx.customer.orderCount > 0) throw CheckoutException("Kupongen gjelder bare første ordre")
        CouponEffect(extraDiscount = 100.0)
    },
    "FRIFRAKT" to Coupon { CouponEffect(freeShipping = true) },
)

// =====================================================================================
//  Bonuspoeng: også en liten strategi per kundetype
// =====================================================================================
fun loyaltyPoints(customer: Customer, total: Double): Int {
    val base = Math.floor(total / 10).toInt()
    return when (customer.type) {
        CustomerType.PREMIUM -> base * 2
        CustomerType.BUSINESS -> 0
        else -> base
    }
}

// =====================================================================================
//  Priskalkulatoren setter sammen strategiene. Den har ingen sideeffekter og er lett å teste.
// =====================================================================================
class PriceCalculator(private val couponRepository: CouponRepository) {

    fun calculate(
        customer: Customer,
        lines: List<OrderLine>,
        couponCode: String?,
        shippingMethod: String,
        giftWrap: Boolean,
    ): PriceBreakdown {
        val subtotal = lines.fold(0.0) { acc, line -> acc + line.total }
        val weight = lines.sumOf { it.weightGrams }

        val customerDiscount = customerDiscounts.getValue(customer.type).discount(subtotal)
        val couponEffect = couponCode?.let { resolveCoupon(customer, it, subtotal, customerDiscount) } ?: CouponEffect()
        val discount = customerDiscount + couponEffect.extraDiscount

        val strategy = shippingStrategies[shippingMethod] ?: throw CheckoutException("Ukjent fraktmetode")
        val freeShipping = couponEffect.freeShipping ||
            (customer.type == CustomerType.PREMIUM && subtotal >= 1000)
        val shipping = if (freeShipping) 0.0 else strategy.price(weight)

        val gift = if (giftWrap) 49.0 else 0.0
        val total = round2(maxOf(subtotal - discount + shipping + gift, 0.0))
        val mva = round2(total * 0.15 / 1.15)

        return PriceBreakdown(subtotal, discount, shipping, gift, total, mva)
    }

    private fun resolveCoupon(customer: Customer, code: String, subtotal: Double, customerDiscount: Double): CouponEffect {
        if (couponRepository.isUsed(customer.id, code)) throw CheckoutException("Kupongen er allerede brukt")
        val coupon = coupons[code] ?: throw CheckoutException("Ugyldig kupong")
        return coupon.apply(CouponContext(customer, subtotal, customerDiscount))
    }

    private fun round2(d: Double) = Math.round(d * 100) / 100.0
}
