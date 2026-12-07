package no.bekk.matkassen.events

import no.bekk.matkassen.domain.Order
import no.bekk.matkassen.vendor.AnalyticsTracker
import no.bekk.matkassen.vendor.SendGridMailer
import no.bekk.matkassen.vendor.SlackWebhook
import no.bekk.matkassen.vendor.TwilioSms
import java.util.Locale

// =====================================================================================
//  OBSERVER
//  Checkout publiserer hendelser uten å vite hvem som lytter.
//  En ny reaksjon, som et push-varsel, er en ny lytter. Checkout-koden endres ikke.
// =====================================================================================
sealed interface OrderEvent {
    val order: Order
    data class Placed(override val order: Order) : OrderEvent
    data class Cancelled(override val order: Order) : OrderEvent
}

fun interface OrderEventListener {
    fun on(event: OrderEvent)
}

class OrderEventPublisher(private val listeners: List<OrderEventListener>) {
    fun publish(event: OrderEvent) {
        listeners.forEach { listener ->
            try {
                listener.on(event)
            } catch (e: Exception) {
                // En lytter som feiler, skal ikke stoppe ordren eller de andre lytterne.
                System.err.println("[events] ${listener::class.simpleName} feilet: ${e.message}")
            }
        }
    }
}

internal fun kr(d: Double) = String.format(Locale.US, "%.2f", d)

class EmailNotifier : OrderEventListener {
    override fun on(event: OrderEvent) {
        val o = event.order
        when (event) {
            is OrderEvent.Placed -> SendGridMailer.send(
                o.customer.email, "Ordrebekreftelse ${o.id}",
                "<h1>Takk for bestillingen, ${o.customer.name}!</h1><p>Totalt: ${kr(o.price.total)} kr</p>",
            )
            is OrderEvent.Cancelled -> SendGridMailer.send(
                o.customer.email, "Ordre kansellert ${o.id}",
                "<p>Ordren din er kansellert. ${kr(o.price.total)} kr blir refundert.</p>",
            )
        }
    }
}

class SmsNotifier(private val twilio: TwilioSms) : OrderEventListener {
    override fun on(event: OrderEvent) {
        val o = event.order
        val phone = o.customer.phone
        if (!o.customer.wantsSms || phone == null) return
        val text = when (event) {
            is OrderEvent.Placed -> "Takk for bestillingen! Ordre ${o.id}, totalt ${kr(o.price.total)} kr"
            is OrderEvent.Cancelled -> "Ordre ${o.id} er kansellert. ${kr(o.price.total)} kr blir refundert."
        }
        twilio.sendMessage("Matkassen", phone, text)
    }
}

class LargeOrderSlackAlert(private val threshold: Double = 2000.0) : OrderEventListener {
    override fun on(event: OrderEvent) {
        val o = event.order
        if (event is OrderEvent.Placed && o.price.total >= threshold) {
            SlackWebhook.post("#store-ordre", "Stor ordre ${o.id} fra ${o.customer.name}: ${kr(o.price.total)} kr")
        }
    }
}

class AnalyticsListener : OrderEventListener {
    override fun on(event: OrderEvent) {
        val o = event.order
        when (event) {
            is OrderEvent.Placed -> AnalyticsTracker.track(
                "order_completed",
                mapOf(
                    "orderId" to o.id, "customerType" to o.customer.type.name, "total" to o.price.total,
                    "payment" to o.paymentMethod, "shipping" to o.shippingMethod,
                ),
            )
            is OrderEvent.Cancelled -> AnalyticsTracker.track(
                "order_cancelled", mapOf("orderId" to o.id, "total" to o.price.total),
            )
        }
    }
}
