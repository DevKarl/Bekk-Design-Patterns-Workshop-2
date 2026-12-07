package no.bekk.matkassen.app

import no.bekk.matkassen.Db
import no.bekk.matkassen.db.JdbcCouponRepository
import no.bekk.matkassen.db.JdbcCustomerRepository
import no.bekk.matkassen.db.JdbcOrderRepository
import no.bekk.matkassen.db.JdbcProductRepository
import no.bekk.matkassen.domain.CustomerRepository
import no.bekk.matkassen.domain.OrderRepository
import no.bekk.matkassen.domain.ProductRepository
import no.bekk.matkassen.events.AnalyticsListener
import no.bekk.matkassen.events.EmailNotifier
import no.bekk.matkassen.events.LargeOrderSlackAlert
import no.bekk.matkassen.events.OrderEventPublisher
import no.bekk.matkassen.events.SmsNotifier
import no.bekk.matkassen.pricing.PriceCalculator
import no.bekk.matkassen.vendor.TwilioSms

/**
 * Composition root: det eneste stedet som vet hvordan alt henger sammen.
 * I en Spring- eller Ktor-app ville DI-rammeverket gjort denne jobben.
 * Hemmeligheter leses fra miljøvariabler i stedet for å ligge i koden.
 */
class AppConfig {
    private fun env(key: String, default: String) = System.getenv(key) ?: default

    val products: ProductRepository = JdbcProductRepository(Db::conn)
    val customers: CustomerRepository = JdbcCustomerRepository(Db::conn)
    val orders: OrderRepository = JdbcOrderRepository(Db::conn, customers, products)
    private val coupons = JdbcCouponRepository(Db::conn)

    private val twilio = TwilioSms(env("TWILIO_SID", "AC_test"))

    val checkoutService = CheckoutService(
        customers = customers,
        products = products,
        orders = orders,
        couponRepository = coupons,
        priceCalculator = PriceCalculator(coupons),
        events = OrderEventPublisher(
            listOf(EmailNotifier(), SmsNotifier(twilio), LargeOrderSlackAlert(), AnalyticsListener()),
        ),
    )
}
