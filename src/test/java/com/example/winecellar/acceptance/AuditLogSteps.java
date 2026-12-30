package com.example.winecellar.acceptance;

import com.example.winecellar.application.InterpretedLabel;
import com.example.winecellar.application.UserRepository;
import com.example.winecellar.application.WineService;
import com.example.winecellar.domain.User.UserId;
import com.example.winecellar.domain.Wine;
import com.example.winecellar.infrastructure.excel.WineRowWriter;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.sv.Givet;
import io.cucumber.java.sv.När;
import io.cucumber.java.sv.Så;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Auditloggen (WINE-60). Handlingarna görs genom den riktiga webb- och säkerhetskedjan (MockMvc
 * mot hela Spring-kontexten) och raderna läses direkt ur tabellen. Användare, inloggning och
 * radering återanvänds från AdminSteps och LastLoginSteps.
 */
public class AuditLogSteps {

    private static final String TRIGGER = "audit_log_fail_trigger";

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WineService wineService;

    @Autowired
    private FakeLabelInterpreter labelInterpreter;

    private MockMvc mockMvc;
    private final MockHttpSession session = new MockHttpSession();
    private ResultActions lastPage;
    private String lastHtml;

    @Before
    public void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();
        jdbcTemplate.update("delete from audit_events");
    }

    @After
    public void dropFailureTrigger() {
        jdbcTemplate.execute("drop trigger if exists " + TRIGGER + " on audit_events");
        jdbcTemplate.execute("drop function if exists " + TRIGGER + "()");
    }

    @Givet("att etiketten inte går att tolka")
    public void attEtikettenInteGårAttTolka() {
        labelInterpreter.willFail();
    }

    @Givet("att etiketten tolkas till vinet {string}")
    public void attEtikettenTolkas(String name) {
        labelInterpreter.willReturn(new InterpretedLabel(name, null, null, null, null));
    }

    /** Ett riktigt databasfel: en trigger som avvisar varje ny loggrad. */
    @Givet("att auditloggen inte går att skriva till")
    public void attAuditloggenInteGårAttSkrivaTill() {
        jdbcTemplate.execute("create or replace function " + TRIGGER + "() returns trigger as $$ "
                + "begin raise exception 'simulerat fel i auditloggen'; end; $$ language plpgsql");
        jdbcTemplate.execute("create trigger " + TRIGGER + " before insert on audit_events "
                + "for each row execute function " + TRIGGER + "()");
    }

    @När("{string} lägger till vinet {string} i webbgränssnittet")
    public void läggerTill(String username, String name) throws Exception {
        perform(username, post("/wines").param("name", name).param("quantity", "1").with(csrf()))
                .andExpect(status().is3xxRedirection());
    }

    @När("{string} ändrar vinet {string} i webbgränssnittet")
    public void ändrar(String username, String name) throws Exception {
        perform(username, post("/wines/{id}/redigera", wine(username, name).id().value())
                .param("name", name).param("quantity", "2").with(csrf()))
                .andExpect(status().is3xxRedirection());
    }

    @När("{string} raderar vinet {string} i webbgränssnittet")
    public void raderar(String username, String name) throws Exception {
        perform(username, post("/wines/{id}/radera", wine(username, name).id().value()).with(csrf()))
                .andExpect(status().is3xxRedirection());
    }

    @När("{string} ökar antalet på vinet {string} från dubblettvarningen")
    public void ökarAntalet(String username, String name) throws Exception {
        perform(username, post("/wines/{id}/dubblett-oka-antal", wine(username, name).id().value()).with(csrf()))
                .andExpect(status().is3xxRedirection());
    }

    @När("{string} importerar vinerna {string} och {string} från en Excel-fil")
    public void importerar(String username, String first, String second) throws Exception {
        MockMultipartFile file = new MockMultipartFile("fil", "viner.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", workbook(first, second));
        perform(username, multipart("/import").file(file).with(csrf())).andExpect(status().isOk());
        perform(username, post("/import/commit").with(csrf())).andExpect(status().is3xxRedirection());
    }

    @När("{string} söker på {string} med vintypen {string}")
    public void söker(String username, String search, String wineType) throws Exception {
        toolbar(username, search, wineType, "NAME");
    }

    @När("{string} byter sortering för sökningen {string} med vintypen {string}")
    public void byterSortering(String username, String search, String wineType) throws Exception {
        toolbar(username, search, wineType, "PRICE");
    }

    @När("{string} visar vinlistan")
    public void visarVinlistan(String username) throws Exception {
        perform(username, get("/")).andExpect(status().isOk());
    }

    @När("{string} fotograferar en etikett")
    public void fotograferar(String username) throws Exception {
        perform(username, multipart("/wines/tolka-etikett")
                .file(new MockMultipartFile("bild", "etikett.jpg", "image/jpeg", new byte[] {1, 2, 3}))
                .with(csrf()))
                .andExpect(status().isOk());
    }

    @När("{string} öppnar loggsidan och filtrerar på {string}")
    public void öppnarLoggsidan(String username, String filter) throws Exception {
        MvcResult result = mockMvc.perform(get("/admin/logg").param("username", filter).with(admin(username)))
                .andExpect(status().isOk()).andReturn();
        lastHtml = result.getResponse().getContentAsString();
    }

    @När("{string} försöker öppna loggsidan")
    public void försökerÖppnaLoggsidan(String username) throws Exception {
        lastPage = perform(username, get("/admin/logg"));
    }

    @Så("ska åtkomsten nekas")
    public void skaÅtkomstenNekas() throws Exception {
        lastPage.andExpect(status().isForbidden());
    }

    @Så("ska loggsidan visa mer info {string} före {string}")
    public void skaVisaFöre(String first, String second) {
        assertThat(lastHtml).contains(">" + first + "<", ">" + second + "<");
        assertThat(lastHtml.indexOf(">" + first + "<")).isLessThan(lastHtml.indexOf(">" + second + "<"));
    }

    @Så("ska loggsidan inte visa {string}")
    public void skaInteVisa(String text) {
        assertThat(lastHtml).doesNotContain(text);
    }

    @Så("ska loggen vara tom")
    public void skaLoggenVaraTom() {
        assertThat(rows()).isEmpty();
    }

    @Så("ska loggen ha {int} rad med händelsen {string}")
    public void skaLoggenHa(int count, String action) {
        assertThat(rows()).filteredOn(row -> action.equals(row.get("action"))).hasSize(count);
    }

    @Så("ska loggen innehålla en rad {string} för {string} utan mer info med utfallet {string}")
    public void skaInnehållaUtanMerInfo(String action, String username, String outcome) {
        assertRow(action, username, null, outcome);
    }

    @Så("ska loggen innehålla en rad {string} för {string} med mer info {string} och utfallet {string}")
    public void skaInnehålla(String action, String username, String details, String outcome) {
        assertRow(action, username, details, outcome);
    }

    @Så("ska vinet {string} vara sparat för {string}")
    public void skaVaraSparat(String name, String username) {
        assertThat(wine(username, name)).isNotNull();
    }

    private void assertRow(String action, String username, String details, String outcome) {
        assertThat(rows()).filteredOn(row -> action.equals(row.get("action"))
                        && username.equals(row.get("username"))
                        && java.util.Objects.equals(details, row.get("details"))
                        && outcome.equals(row.get("outcome")))
                .hasSize(1);
    }

    private List<Map<String, Object>> rows() {
        return jdbcTemplate.queryForList("select username, action, details, outcome from audit_events");
    }

    /** Verktygsraden skickar alltid sort och direction tillsammans med filtret. */
    private void toolbar(String username, String search, String wineType, String sort) throws Exception {
        perform(username, get("/").param("search", search).param("wineType", wineType)
                .param("sort", sort).param("direction", "ASCENDING").param("minQuantity", "1"))
                .andExpect(status().isOk());
    }

    private ResultActions perform(String username, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.session(session).with(user(username)));
    }

    private ResultActions perform(String username,
            org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.session(session).with(user(username)));
    }

    private static RequestPostProcessor admin(String username) {
        return user(username).roles("ADMIN");
    }

    private Wine wine(String username, String name) {
        UserId owner = userRepository.findByUsername(username).orElseThrow().id();
        return wineService.listWines(owner).stream().filter(w -> w.name().equals(name)).findFirst().orElseThrow();
    }

    private static byte[] workbook(String... names) throws IOException {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet(WineRowWriter.SHEET_NAME);
            sheet.createRow(0);
            for (int i = 0; i < names.length; i++) {
                Row row = sheet.createRow(i + 1);
                row.createCell(6).setCellValue(names[i]);
                row.createCell(10).setCellValue(1);
            }
            workbook.write(out);
            return out.toByteArray();
        }
    }
}
