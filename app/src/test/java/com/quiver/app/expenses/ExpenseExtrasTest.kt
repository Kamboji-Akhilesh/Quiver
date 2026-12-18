package com.quiver.app.expenses

import com.quiver.app.expenses.data.Expense
import com.quiver.app.expenses.data.ExpenseCategory
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ExpenseExtrasTest {
    @Test fun budgetLevels() {
        assertEquals(0, ExpenseExtras.level(79, 100)); assertEquals(80, ExpenseExtras.level(80, 100))
        assertEquals(100, ExpenseExtras.level(100, 100)); assertEquals(0, ExpenseExtras.level(500, 0))
    }

    @Test fun subscriptionsNeedThreeMonths() {
        val z = ZoneId.of("UTC")
        fun e(id: Long, m: Int, p: Long) = Expense(id, p, ExpenseCategory.OTHER, "Netflix", LocalDate.of(2026, m, 5).atStartOfDay(z).toInstant().toEpochMilli())
        assertEquals(1, ExpenseExtras.recurring(listOf(e(1, 1, 19900), e(2, 2, 19900), e(3, 3, 19900)), z).size)
        assertEquals(0, ExpenseExtras.recurring(listOf(e(1, 1, 19900), e(2, 2, 19900)), z).size)
        assertEquals(0, ExpenseExtras.recurring(listOf(e(1, 1, 19900), e(2, 2, 90000), e(3, 3, 19900)), z).size)
    }
}
