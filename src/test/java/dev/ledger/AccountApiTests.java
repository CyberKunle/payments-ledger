package dev.ledger;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AccountApiTests {
    @Autowired
    MockMvc mvc;

    @Test
    void createsAccount() throws Exception{
        mvc.perform(post("/accounts")

                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"ownerName": "Ada",
                        "currency": "GBP"}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())

                .andExpect(jsonPath("$.ownerName").value("Ada"))
                .andExpect(jsonPath("$.currency").value("GBP"))
                .andExpect(jsonPath("$.balanceMinor").value(0));
    }

    @Test
    void rejectLowerCaseCurrency() throws Exception{
        mvc.perform(post("/accounts")

                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                        {"ownerName": "Ada",
                        "currency": "gbp"}"""))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createsAndReadsBackAccount() throws Exception{
        String body = mvc.perform(post("/accounts")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"ownerName": "Adam",
                        "currency": "GBP"}"""))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String id = JsonPath.read(body, "$.id");

        mvc.perform(get("/accounts/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.ownerName").value("Adam"))
                .andExpect(jsonPath("$.currency").value("GBP"));
    }
}
