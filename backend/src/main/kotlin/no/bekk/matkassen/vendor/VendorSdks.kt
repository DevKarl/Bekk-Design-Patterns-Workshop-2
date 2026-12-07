package no.bekk.matkassen.vendor

/*
 * ============================================================================
 *  TREDJEPARTSKODE – IKKE ENDRE DENNE FILEN
 * ============================================================================
 *  Disse klassene etterligner SDK-er fra eksterne leverandører (Stripe, Vipps,
 *  Klarna, SendGrid, Twilio, Slack og et analyseverktøy). Ekte SDK-er ville gjort
 *  nettverkskall. Her skrives kallene bare ut til konsollen.
 *
 *  Legg merke til at leverandørene har helt ulike API-er: forskjellige enheter
 *  (øre, cents og kroner), forskjellige returtyper og forskjellige måter å melde
 *  feil på. I dag bruker appen bare Stripe. Vipps og Klarna er klare til bruk.
 *
 *  Alle betalingskallene kan kaste java.net.SocketTimeoutException hvis
 *  leverandøren ikke svarer i tide.
 * ============================================================================
 */

private fun call(text: String) = println("[ekstern] $text")

// ---------- Stripe: beløp i cents (Long), returnerer et Charge-objekt ----------
data class StripeCharge(val id: String, val status: String)

class StripeClient(private val apiKey: String) {
    fun createCharge(amountCents: Long, currency: String, description: String): StripeCharge {
        call("stripe.charge amount=$amountCents currency=$currency desc=$description")
        if (amountCents > 5_000_000) return StripeCharge("ch_declined", "failed")
        return StripeCharge("ch_${description.hashCode().toUInt()}", "succeeded")
    }

    fun createRefund(chargeId: String, amountCents: Long): Boolean {
        call("stripe.refund charge=$chargeId amount=$amountCents")
        return true
    }
}

// ---------- Vipps: beløp i øre (Int), krever telefonnummer, svarer med Map ----------
object VippsApi {
    fun initiatePayment(orderId: String, amountOre: Int, phoneNumber: String): Map<String, String> {
        call("vipps.initiate order=$orderId amount=$amountOre phone=$phoneNumber")
        if (!phoneNumber.startsWith("+47")) return mapOf("state" to "REJECTED", "reason" to "INVALID_PHONE")
        return mapOf("state" to "RESERVED", "reference" to "vipps-$orderId")
    }

    fun cancelPayment(reference: String): Map<String, String> {
        call("vipps.cancel ref=$reference")
        return mapOf("state" to "CANCELLED")
    }
}

// ---------- Klarna: beløp i kroner (Double), egen ordrestruktur, kaster exceptions ----------
data class KlarnaOrderLine(val name: String, val quantity: Int, val unitPrice: Double)
data class KlarnaOrder(val merchantRef: String, val lines: List<KlarnaOrderLine>, val totalAmount: Double)
class KlarnaException(msg: String) : RuntimeException(msg)

class KlarnaSdk(private val merchantId: String) {
    // NB: Ved timeout hos Klarna kan fakturaen likevel være opprettet på deres side.
    fun authorize(order: KlarnaOrder): String {
        call("klarna.authorize ref=${order.merchantRef} total=${String.format(java.util.Locale.US, "%.2f", order.totalAmount)} lines=${order.lines.size}")
        if (order.totalAmount < 200.0) throw KlarnaException("Minimum amount for invoice is 200 NOK")
        return "klarna-auth-${order.merchantRef}"
    }

    fun release(authToken: String) {
        call("klarna.release token=$authToken")
    }
}

// ---------- Varsling ----------
object SendGridMailer {
    fun send(to: String, subject: String, html: String) {
        call("email to=$to subject=$subject")
    }
}

class TwilioSms(private val accountSid: String) {
    fun sendMessage(from: String, to: String, body: String) {
        call("sms from=$from to=$to body=$body")
    }
}

object SlackWebhook {
    fun post(channel: String, text: String) {
        call("slack channel=$channel text=$text")
    }
}

object AnalyticsTracker {
    fun track(event: String, props: Map<String, Any?>) {
        call("analytics event=$event props=${props.toSortedMap()}")
    }
}
