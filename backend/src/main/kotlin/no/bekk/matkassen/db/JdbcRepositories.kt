package no.bekk.matkassen.db

import no.bekk.matkassen.domain.CouponRepository
import no.bekk.matkassen.domain.Customer
import no.bekk.matkassen.domain.CustomerRepository
import no.bekk.matkassen.domain.CustomerType
import no.bekk.matkassen.domain.Order
import no.bekk.matkassen.domain.OrderLine
import no.bekk.matkassen.domain.OrderRepository
import no.bekk.matkassen.domain.OrderStatus
import no.bekk.matkassen.domain.PriceBreakdown
import no.bekk.matkassen.domain.Product
import no.bekk.matkassen.domain.ProductRepository
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Types

/*
 * JDBC-implementasjoner av repositoriene.
 * All SQL i appen bor her, og alt bruker PreparedStatement (ingen SQL-injeksjon via strengsammenslåing).
 * Tilkoblingen sendes inn som en funksjon, så repositoriene vet ikke hvor den kommer fra.
 */

private fun <T> Connection.query(sql: String, vararg args: Any?, map: (ResultSet) -> T): List<T> =
    prepare(sql, args).use { ps ->
        ps.executeQuery().use { rs ->
            buildList { while (rs.next()) add(map(rs)) }
        }
    }

private fun Connection.update(sql: String, vararg args: Any?): Int = prepare(sql, args).use { it.executeUpdate() }

private fun Connection.prepare(sql: String, args: Array<out Any?>): PreparedStatement =
    prepareStatement(sql).apply {
        args.forEachIndexed { i, a -> if (a == null) setNull(i + 1, Types.VARCHAR) else setObject(i + 1, a) }
    }

class JdbcProductRepository(private val conn: () -> Connection) : ProductRepository {
    private fun map(rs: ResultSet) = Product(
        id = rs.getString("id"),
        name = rs.getString("name"),
        category = rs.getString("category"),
        price = rs.getDouble("price"),
        weightGrams = rs.getInt("weight_grams"),
        stock = rs.getInt("stock"),
    )

    override fun find(id: String) = conn().query("SELECT * FROM products WHERE id = ?", id, map = ::map).firstOrNull()
    override fun findAll() = conn().query("SELECT * FROM products ORDER BY id", map = ::map)
    override fun adjustStock(id: String, delta: Int) {
        conn().update("UPDATE products SET stock = stock + ? WHERE id = ?", delta, id)
    }
}

class JdbcCustomerRepository(private val conn: () -> Connection) : CustomerRepository {
    private fun map(rs: ResultSet) = Customer(
        id = rs.getString("id"),
        name = rs.getString("name"),
        type = CustomerType.valueOf(rs.getString("customer_type")),
        email = rs.getString("email"),
        phone = rs.getString("phone"),
        wantsSms = rs.getBoolean("wants_sms"),
        points = rs.getInt("points"),
        orderCount = rs.getInt("order_count"),
    )

    override fun find(id: String) = conn().query("SELECT * FROM customers WHERE id = ?", id, map = ::map).firstOrNull()
    override fun findAll() = conn().query("SELECT * FROM customers ORDER BY id", map = ::map)
    override fun registerOrder(id: String, pointsEarned: Int) {
        conn().update("UPDATE customers SET order_count = order_count + 1, points = points + ? WHERE id = ?", pointsEarned, id)
    }
    override fun adjustPoints(id: String, delta: Int) {
        conn().update("UPDATE customers SET points = points + ? WHERE id = ?", delta, id)
    }
}

class JdbcOrderRepository(
    private val conn: () -> Connection,
    private val customers: CustomerRepository,
    private val products: ProductRepository,
) : OrderRepository {

    override fun nextId(): String {
        val next = conn().query("SELECT next_value FROM counters WHERE name = 'order_id'") { it.getInt(1) }.single()
        conn().update("UPDATE counters SET next_value = next_value + 1 WHERE name = 'order_id'")
        return "MK-$next"
    }

    override fun save(order: Order) {
        val p = order.price
        conn().update(
            "INSERT INTO orders (id, customer_id, subtotal, discount, shipping, gift_wrap, total, mva, payment_method, " +
                "payment_ref, shipping_method, coupon, status, loyalty_points) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            order.id, order.customer.id, p.subtotal, p.discount, p.shipping, p.giftWrap > 0, p.total, p.mva,
            order.paymentMethod, order.paymentRef, order.shippingMethod, order.coupon, order.status.name, order.loyaltyPointsEarned,
        )
        order.lines.forEachIndexed { i, line ->
            conn().update(
                "INSERT INTO order_lines (order_id, line_no, product_id, quantity, unit_price) VALUES (?, ?, ?, ?, ?)",
                order.id, i, line.product.id, line.quantity, line.unitPrice,
            )
        }
    }

    override fun updateStatus(order: Order) {
        conn().update("UPDATE orders SET status = ? WHERE id = ?", order.status.name, order.id)
    }

    override fun find(id: String): Order? =
        conn().query("SELECT * FROM orders WHERE id = ?", id, map = ::mapOrder).firstOrNull()

    override fun findByCustomer(customerId: String): List<Order> =
        conn().query("SELECT * FROM orders WHERE customer_id = ? ORDER BY id DESC", customerId, map = ::mapOrder)

    private fun mapOrder(rs: ResultSet): Order {
        val id = rs.getString("id")
        val customer = requireNotNull(customers.find(rs.getString("customer_id")))
        val lines = conn().query(
            "SELECT product_id, quantity, unit_price FROM order_lines WHERE order_id = ? ORDER BY line_no", id,
        ) { l -> OrderLine(requireNotNull(products.find(l.getString(1))), l.getInt(2), l.getDouble(3)) }

        return Order.Builder(id, customer)
            .lines(lines)
            .price(
                PriceBreakdown(
                    subtotal = rs.getDouble("subtotal"),
                    discount = rs.getDouble("discount"),
                    shipping = rs.getDouble("shipping"),
                    giftWrap = if (rs.getBoolean("gift_wrap")) 49.0 else 0.0,
                    total = rs.getDouble("total"),
                    mva = rs.getDouble("mva"),
                ),
            )
            .payment(rs.getString("payment_method"), rs.getString("payment_ref"))
            .shipping(rs.getString("shipping_method"))
            .coupon(rs.getString("coupon"))
            .loyaltyPoints(rs.getInt("loyalty_points"))
            .status(OrderStatus.valueOf(rs.getString("status")))
            .build()
    }
}

class JdbcCouponRepository(private val conn: () -> Connection) : CouponRepository {
    override fun isUsed(customerId: String, code: String) =
        conn().query("SELECT COUNT(*) FROM used_coupons WHERE customer_id = ? AND code = ?", customerId, code) { it.getInt(1) }
            .single() > 0

    override fun markUsed(customerId: String, code: String) {
        conn().update("INSERT INTO used_coupons (customer_id, code) VALUES (?, ?)", customerId, code)
    }
}
