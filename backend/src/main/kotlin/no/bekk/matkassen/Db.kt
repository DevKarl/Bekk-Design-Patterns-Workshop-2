package no.bekk.matkassen

import java.sql.Connection
import java.sql.DriverManager

// Databaseoppsett: tilkobling, skjema og testdata.
//
// SINGLETON: det finnes bare én database, så dette er et object. Men bare JDBC-repositoriene i db/
// og oppstarten bruker det direkte. Forretningslogikken kjenner bare repository-interfacene i domain/
// og vet ikke at det finnes en database.
//
// Lokalt havner databasen i ./data/matkassen (H2, opprettes automatisk ved oppstart).
object Db {
    var url: String = System.getProperty("matkassen.db.url")
        ?: System.getenv("MATKASSEN_DB_URL")
        ?: "jdbc:h2:file:./data/matkassen"

    private var connection: Connection? = null

    fun conn(): Connection {
        if (connection == null || connection!!.isClosed) {
            connection = DriverManager.getConnection(url)
        }
        return connection!!
    }

    // Oppretter tabellene og fyller inn testdata hvis databasen er tom.
    fun initIfEmpty() {
        if (!tableExists("PRODUCTS")) reset()
    }

    // Sletter alt og starter på nytt med testdata.
    fun reset() {
        // Åpne en ny tilkobling, så ingen gamle spørringer blokkerer DROP TABLE.
        connection?.close()
        connection = null
        val c = conn()
        for (t in listOf("ORDER_LINES", "ORDERS", "USED_COUPONS", "COUNTERS", "CUSTOMERS", "PRODUCTS")) {
            if (tableExists(t)) c.createStatement().use { it.executeUpdate("DROP TABLE $t") }
        }
        val s = c.createStatement()
        s.executeUpdate(
            "CREATE TABLE products (id VARCHAR(10) PRIMARY KEY, name VARCHAR(100) NOT NULL, category VARCHAR(30) NOT NULL, " +
                "price DOUBLE NOT NULL, weight_grams INT NOT NULL, stock INT NOT NULL)",
        )
        s.executeUpdate(
            "CREATE TABLE customers (id VARCHAR(10) PRIMARY KEY, name VARCHAR(100) NOT NULL, customer_type VARCHAR(20) NOT NULL, " +
                "email VARCHAR(100) NOT NULL, phone VARCHAR(20), wants_sms BOOLEAN NOT NULL, points INT NOT NULL, order_count INT NOT NULL)",
        )
        s.executeUpdate(
            "CREATE TABLE orders (id VARCHAR(20) PRIMARY KEY, customer_id VARCHAR(10) NOT NULL, subtotal DOUBLE NOT NULL, " +
                "discount DOUBLE NOT NULL, shipping DOUBLE NOT NULL, gift_wrap BOOLEAN NOT NULL, total DOUBLE NOT NULL, mva DOUBLE NOT NULL, " +
                "payment_method VARCHAR(20) NOT NULL, payment_ref VARCHAR(100), shipping_method VARCHAR(20) NOT NULL, " +
                "coupon VARCHAR(30), status VARCHAR(20) NOT NULL, loyalty_points INT NOT NULL)",
        )
        s.executeUpdate(
            "CREATE TABLE order_lines (order_id VARCHAR(20) NOT NULL, line_no INT NOT NULL, product_id VARCHAR(10) NOT NULL, " +
                "quantity INT NOT NULL, unit_price DOUBLE NOT NULL)",
        )
        s.executeUpdate("CREATE TABLE used_coupons (customer_id VARCHAR(10) NOT NULL, code VARCHAR(30) NOT NULL)")
        s.executeUpdate("CREATE TABLE counters (name VARCHAR(30) PRIMARY KEY, next_value INT NOT NULL)")

        s.executeUpdate("INSERT INTO counters VALUES ('order_id', 1000)")

        s.executeUpdate("INSERT INTO products VALUES ('p1', 'Laksefilet 400 g', 'Fisk', 129.90, 450, 20)")
        s.executeUpdate("INSERT INTO products VALUES ('p2', 'Kyllingkjøttdeig 500 g', 'Kjøtt', 64.90, 520, 50)")
        s.executeUpdate("INSERT INTO products VALUES ('p3', 'Grønnsakskasse', 'Frukt og grønt', 199.00, 3000, 10)")
        s.executeUpdate("INSERT INTO products VALUES ('p4', 'Økologisk lettmelk 1 l', 'Meieri', 24.90, 1050, 100)")
        s.executeUpdate("INSERT INTO products VALUES ('p5', 'Surdeigsbrød', 'Bakeri', 49.00, 800, 15)")
        s.executeUpdate("INSERT INTO products VALUES ('p6', 'Norvegia 1 kg', 'Meieri', 149.90, 1000, 8)")
        s.executeUpdate("INSERT INTO products VALUES ('p7', 'Middagskasse familie, 4 pers.', 'Middagskasser', 899.00, 9000, 5)")

        s.executeUpdate("INSERT INTO customers VALUES ('c1', 'Ola Nordmann', 'PRIVATE', 'ola@example.no', '+4791234567', TRUE, 0, 0)")
        s.executeUpdate("INSERT INTO customers VALUES ('c2', 'Kari Student', 'STUDENT', 'kari@uio.no', '+4799887766', FALSE, 120, 3)")
        s.executeUpdate("INSERT INTO customers VALUES ('c3', 'Per Premium', 'PREMIUM', 'per@firma.no', '+4745454545', TRUE, 2000, 40)")
        s.executeUpdate("INSERT INTO customers VALUES ('c4', 'Bekk AS', 'BUSINESS', 'innkjop@bekk.no', NULL, FALSE, 0, 12)")
        s.executeUpdate("INSERT INTO customers VALUES ('c5', 'Lise Svensson', 'PRIVATE', 'lise@example.se', '98765432', TRUE, 10, 1)")
        s.close()
    }

    private fun tableExists(name: String): Boolean {
        conn().metaData.getTables(null, null, name, null).use { return it.next() }
    }
}
