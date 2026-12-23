package com.lynra.kafkatower.ownership.service;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class CsvWriterTest {

    @Test
    void cellsWithSeparatorsQuotesOrLineBreaksAreQuoted() {
        CsvWriter csv = new CsvWriter();

        csv.row(Arrays.asList("plain", "a,b", "say \"hi\"", "two\nlines", null, 7));

        assertThat(csv.text()).isEqualTo("plain,\"a,b\",\"say \"\"hi\"\"\",\"two\nlines\",,7\r\n");
    }

    @Test
    void cellsThatASpreadsheetWouldRunAsFormulasAreDefused() {
        CsvWriter csv = new CsvWriter();

        csv.row(Arrays.asList("=SUM(A1)", "+1", "-1", "@cmd", "fine=ok"));

        assertThat(csv.text()).isEqualTo("'=SUM(A1),'+1,'-1,'@cmd,fine=ok\r\n");
    }
}
