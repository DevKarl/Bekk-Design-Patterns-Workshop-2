package no.bekk.matkassen

import no.bekk.matkassen.web.startServer

fun main() {
    Db.initIfEmpty()
    val port = (System.getenv("PORT") ?: "8080").toInt()
    startServer(port)
    println("Matkassen-backend kjører på http://localhost:$port (database: ${Db.url})")
}
