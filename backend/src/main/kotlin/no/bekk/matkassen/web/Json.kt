package no.bekk.matkassen.web

import no.bekk.matkassen.domain.Customer
import no.bekk.matkassen.domain.Order
import no.bekk.matkassen.domain.Product
import java.util.Locale

/** Enkel JSON-skriving uten bibliotek, så prosjektet har så få avhengigheter som mulig. */
object Json {
    fun string(s: String?) = if (s == null) "null" else "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    fun array(items: List<String>) = items.joinToString(",", "[", "]")
    fun money(d: Double) = String.format(Locale.US, "%.2f", d)

    fun product(p: Product) =
        "{\"id\":${string(p.id)},\"name\":${string(p.name)},\"category\":${string(p.category)}," +
            "\"price\":${p.price},\"weightGrams\":${p.weightGrams},\"stock\":${p.stock}}"

    fun customer(c: Customer) =
        "{\"id\":${string(c.id)},\"name\":${string(c.name)},\"type\":${string(c.type.name)}," +
            "\"email\":${string(c.email)},\"phone\":${string(c.phone)},\"points\":${c.points},\"orderCount\":${c.orderCount}}"

    fun order(o: Order): String {
        val lines = o.lines.map { l ->
            "{\"productId\":${string(l.product.id)},\"name\":${string(l.product.name)}," +
                "\"quantity\":${l.quantity},\"unitPrice\":${l.unitPrice}}"
        }
        return "{\"id\":${string(o.id)},\"status\":${string(o.status.name)},\"total\":${money(o.price.total)}," +
            "\"payment\":${string(o.paymentMethod)},\"shipping\":${string(o.shippingMethod)},\"lines\":${array(lines)}}"
    }
}
