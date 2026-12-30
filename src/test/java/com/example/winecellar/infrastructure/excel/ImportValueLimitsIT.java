package com.example.winecellar.infrastructure.excel;

import com.example.winecellar.application.UserRepository;
import com.example.winecellar.application.WineService;
import com.example.winecellar.domain.Wine;
import com.example.winecellar.support.SharedPostgres;
import com.example.winecellar.support.TestAccounts;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThatCode;

/** Importens gränser får inte vara vidare än databasens: värden på gränsen ska gå att spara. */
@SpringBootTest
class ImportValueLimitsIT extends SharedPostgres {

    @Autowired
    private TestAccounts testAccounts;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WineService wineService;

    @Test
    void skaSparaEnRadMedVärdenPåGränsen() throws IOException {
        testAccounts.register("importgranser", "testlösenord123");
        var owner = userRepository.findByUsername("importgranser").orElseThrow().id();
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Row row = workbook.createSheet("Vin").createRow(1);
            for (int col : new int[] {1, 5, 6, 15, 21}) {
                row.createCell(col).setCellValue("ö".repeat(255));
            }
            row.createCell(7).setCellValue(9999);
            row.createCell(8).setCellValue(2958465); // 31 december 9999
            var dateStyle = workbook.createCellStyle();
            dateStyle.setDataFormat((short) 14);
            row.getCell(8).setCellStyle(dateStyle);
            row.createCell(9).setCellValue(99_999_999.99);
            row.createCell(10).setCellValue(100_000);
            row.createCell(19).setCellValue(9.9);
            Wine wine = new WineRowParser().parse(row);

            assertThatCode(() -> wineService.save(wine.toBuilder().owner(owner).build()))
                    .doesNotThrowAnyException();
        }
    }
}
