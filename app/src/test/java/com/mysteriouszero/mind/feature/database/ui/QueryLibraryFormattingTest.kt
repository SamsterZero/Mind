package com.mysteriouszero.mind.feature.database.ui

import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class QueryLibraryFormattingTest {
    @Test
    fun `formatHistoryDayBucket labels Today Yesterday and older dates`() {
        val zone = ZoneOffset.UTC
        val now = LocalDate.of(2026, 12, 30).atTime(10, 0).toInstant(zone).toEpochMilli()
        val todayMs = LocalDate.of(2026, 12, 30).atTime(8, 15).toInstant(zone).toEpochMilli()
        val yesterdayMs = LocalDate.of(2026, 12, 29).atTime(22, 45).toInstant(zone).toEpochMilli()
        val olderMs = LocalDate.of(2026, 12, 25).atTime(12, 0).toInstant(zone).toEpochMilli()

        assertEquals("Today", formatHistoryDayBucket(todayMs, now, zone))
        assertEquals("Yesterday", formatHistoryDayBucket(yesterdayMs, now, zone))
        val expectedOlder = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())
            .format(LocalDate.of(2026, 12, 25))
        assertEquals(expectedOlder, formatHistoryDayBucket(olderMs, now, zone))
    }

    @Test
    fun `cleanHistoryErrorText strips SQLite error code noise`() {
        val raw = "no such table: missing_tbl (code 1 SQLITE_ERROR): , while compiling: SELECT * FROM missing_tbl"
        val cleaned = cleanHistoryErrorText(raw)
        assertEquals(
            "no such table: missing_tbl: , while compiling: SELECT * FROM missing_tbl",
            cleaned,
        )
    }

    @Test
    fun `formatSqlPreview strips comments and collapses whitespace while preserving literals`() {
        val sql = """
            -- Header comment
            /* Block
               comment */
            WITH   cte  AS (
                SELECT  '-- not a comment' AS txt
            )
            SELECT  *  FROM  cte;
        """.trimIndent()

        assertEquals(
            "WITH cte AS ( SELECT '-- not a comment' AS txt ) SELECT * FROM cte;",
            formatSqlPreview(sql),
        )
    }

    @Test
    fun `formatSqlPreview preserves bracket identifiers dollar quotes and inner string whitespace`() {
        val sqliteSql = "SELECT  [my--col],  'a   b'  FROM tbl;"
        assertEquals(
            "SELECT [my--col], 'a   b' FROM tbl;",
            formatSqlPreview(sqliteSql, "sqlite"),
        )
        assertEquals(
            "SELECT 'a   b', \$\$x  -- kept\$\$ FROM tbl;",
            formatSqlPreview("SELECT  'a   b',  \$\$x  -- kept\$\$  FROM tbl;", "postgres"),
        )
        assertEquals(
            "SELECT E'it\\'s -- ok' FROM t;",
            formatSqlPreview("SELECT  E'it\\'s -- ok' /* a /* b */ c */ FROM t;", "postgres"),
        )
        assertEquals(
            "SELECT 'a\\'b -- c', \"x\\\"y # z\" FROM t;",
            formatSqlPreview("SELECT 'a\\'b -- c', \"x\\\"y # z\" # comment\nFROM t;", "mysql"),
        )
        // MySQL requires whitespace/control after '--' to treat it as a comment; '1--2' is subtraction + unary negation
        assertEquals("SELECT 1--2 AS value;", formatSqlPreview("SELECT 1--2 AS value;", "mysql"))
        assertEquals("SELECT 1", formatSqlPreview("SELECT 1--2 AS value;", "sqlite"))
        assertEquals("SELECT 1", formatSqlPreview("SELECT 1--2 AS value;", "postgres"))
    }
}
