package no.bekk.matkassen.payment

import no.bekk.matkassen.domain.CheckoutException
import no.bekk.matkassen.vendor.StripeClient

/**
 * SINGLETON
 * Matkassen tar bare kortbetaling via Stripe. Det finnes én Stripe-klient i hele appen,
 * så den ligger i et object som CheckoutService kaller direkte.
 *
 * Det har fungert fint så lenge Stripe var eneste leverandør.
 */
object StripeBetaling {
    private val client = StripeClient(System.getenv("STRIPE_KEY") ?: "sk_test_dummy")

    /** Belaster kunden og returnerer Stripe sin betalingsreferanse. */
    fun betal(orderId: String, kroner: Double): String {
        val charge = client.createCharge(Math.round(kroner * 100), "NOK", "Matkassen ordre $orderId")
        if (charge.status != "succeeded") throw CheckoutException("Betalingen ble avvist")
        return charge.id
    }

    fun refunder(ref: String, kroner: Double) {
        if (!client.createRefund(ref, Math.round(kroner * 100))) throw CheckoutException("Refusjonen feilet")
    }
}
