package no.bekk.matkassen.web

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import no.bekk.matkassen.app.AppConfig
import java.net.InetSocketAddress
import java.net.URLDecoder

/*
 * HTTP-laget: JDK-ens innebygde server og en enkel rutetabell.
 * Rutene leser via repositoriene og skriver via CheckoutController.
 */

class Request(val method: String, val path: String, val params: Map<String, String?>)

class Route(val method: String, val pattern: Regex, val handler: (Request, MatchResult) -> ApiResponse)

private fun ok(body: String) = ApiResponse(200, body)

fun routes(config: AppConfig): List<Route> {
    val checkout = CheckoutController(config.checkoutService)
    return listOf(
        Route("GET", Regex("/api/products")) { _, _ -> ok(Json.array(config.products.findAll().map(Json::product))) },
        Route("GET", Regex("/api/customers")) { _, _ -> ok(Json.array(config.customers.findAll().map(Json::customer))) },
        Route("GET", Regex("/api/orders")) { req, _ ->
            ok(Json.array(config.orders.findByCustomer(req.params["customerId"] ?: "").map(Json::order)))
        },
        Route("POST", Regex("/api/checkout")) { req, _ -> checkout.checkout(req.params) },
        Route("POST", Regex("/api/orders/([^/]+)/cancel")) { _, m -> checkout.cancel(m.groupValues[1]) },
    )
}

fun startServer(port: Int, config: AppConfig = AppConfig()): HttpServer {
    val routes = routes(config)
    val server = HttpServer.create(InetSocketAddress(port), 0)
    server.createContext("/api") { ex ->
        val req = Request(ex.requestMethod, ex.requestURI.path, parseParams(ex))
        println("[http] ${req.method} ${req.path}")
        val response = try {
            routes.firstNotNullOfOrNull { r ->
                if (r.method == req.method) r.pattern.matchEntire(req.path)?.let { r.handler(req, it) } else null
            } ?: ApiResponse(404, "{\"status\":\"ERROR\",\"message\":${Json.string("Fant ikke ${req.method} ${req.path}")}}")
        } catch (e: Exception) {
            e.printStackTrace()
            ApiResponse(500, "{\"status\":\"ERROR\",\"message\":\"Noe gikk galt på serveren\"}")
        }
        send(ex, response)
    }
    server.start()
    return server
}

private fun parseParams(ex: HttpExchange): Map<String, String?> {
    val raw = listOf(ex.requestURI.rawQuery ?: "", String(ex.requestBody.readAllBytes(), Charsets.UTF_8))
    return raw.flatMap { it.split("&") }
        .filter { it.contains("=") }
        .associate { URLDecoder.decode(it.substringBefore("="), "UTF-8") to URLDecoder.decode(it.substringAfter("="), "UTF-8") }
}

private fun send(ex: HttpExchange, response: ApiResponse) {
    val bytes = response.body.toByteArray(Charsets.UTF_8)
    ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
    ex.sendResponseHeaders(response.status, bytes.size.toLong())
    ex.responseBody.use { it.write(bytes) }
}
