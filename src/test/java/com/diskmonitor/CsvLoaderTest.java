package com.diskmonitor;

import com.diskmonitor.CsvLoader.DiskSnapshot;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CsvLoaderTest {

    @Test
    void sortsOutOfOrderDatesPerHost() throws IOException {
        String csv = """
                date,host,used_gb,total_gb,inode_pct
                2026-09-03,db-prod-01,865,1000,66.5
                2026-09-01,db-prod-01,740,1000,62.0
                2026-09-02,db-prod-01,790,1000,64.0
                """;
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        Map<String, List<DiskSnapshot>> result = CsvLoader.parse(
                new BufferedReader(new StringReader(csv)),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        assertEquals("", errBuf.toString(StandardCharsets.UTF_8));
        List<DiskSnapshot> hostRows = result.get("db-prod-01");
        assertEquals(3, hostRows.size());
        assertEquals(LocalDate.of(2026, 9, 1), hostRows.get(0).date());
        assertEquals(LocalDate.of(2026, 9, 2), hostRows.get(1).date());
        assertEquals(LocalDate.of(2026, 9, 3), hostRows.get(2).date());
    }

    @Test
    void keepsLastDuplicateDateHostAndWarnsOnStderr() throws IOException {
        String csv = """
                date,host,used_gb,total_gb,inode_pct
                2026-09-01,db-prod-01,740,1000,62.0
                2026-09-01,db-prod-01,880,1000,70.0
                """;
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        Map<String, List<DiskSnapshot>> result = CsvLoader.parse(
                new BufferedReader(new StringReader(csv)),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        List<DiskSnapshot> hostRows = result.get("db-prod-01");
        assertEquals(1, hostRows.size());
        assertEquals(0, new BigDecimal("880").compareTo(hostRows.get(0).usedGb()));
        assertTrue(errBuf.toString(StandardCharsets.UTF_8).contains("duplicate snapshot"));
    }

    @Test
    void skipsBadRowsWithWarningsAndAllowsUsedGreaterThanTotal() throws IOException {
        String csv = """
                date,host,used_gb,total_gb,inode_pct
                not-a-date,db-prod-01,100,200,10
                2026-09-01,,100,200,10
                2026-09-01,db-prod-01,bad,200,10
                2026-09-01,db-prod-01,100,0,10
                2026-09-01,db-prod-01,-5,200,10
                2026-09-01,db-prod-01,100,200,-1
                2026-09-01,db-prod-01,100,200
                2026-09-02,db-prod-01,250,200,50
                """;
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        Map<String, List<DiskSnapshot>> result = CsvLoader.parse(
                new BufferedReader(new StringReader(csv)),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        String warnings = errBuf.toString(StandardCharsets.UTF_8);
        assertEquals(7, warnings.lines().count());
        List<DiskSnapshot> hostRows = result.get("db-prod-01");
        assertEquals(1, hostRows.size());
        assertEquals(0, new BigDecimal("250").compareTo(hostRows.get(0).usedGb()));
    }

    @Test
    void handlesUtf8BomLeadingBlankLineAndZeroBoundaries() throws IOException {
        String csv = "\uFEFF\n\n  date , host , used_gb , total_gb , inode_pct  \n"
                + "2026-09-01,db-prod-01,0,100,0\n"
                + "2026-09-02,db-prod-01,10,-50,10\n";
        ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
        Map<String, List<DiskSnapshot>> result = CsvLoader.parse(
                new BufferedReader(new StringReader(csv)),
                new PrintStream(errBuf, true, StandardCharsets.UTF_8)
        );

        assertTrue(errBuf.toString(StandardCharsets.UTF_8).contains("total_gb must be > 0"));
        List<DiskSnapshot> hostRows = result.get("db-prod-01");
        assertEquals(1, hostRows.size());
        assertEquals(0, BigDecimal.ZERO.compareTo(hostRows.get(0).usedGb()));
    }
}
