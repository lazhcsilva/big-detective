package br.com.bugdetective.shared.web;

import br.com.bugdetective.shared.exception.BusinessException;
import br.com.bugdetective.shared.exception.ConflictException;
import br.com.bugdetective.shared.exception.ResourceNotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class GlobalExceptionHandlerTest {
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new Fixture())
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @ParameterizedTest
    @CsvSource({
            "missing,404,Projeto não encontrado.",
            "duplicate,409,Revisão já cadastrada.",
            "business,422,Projeto arquivado.",
            "database,409,A operação viola uma restrição de integridade dos dados.",
            "internal,500,Não foi possível concluir a operação."
    })
    void returnsPublicProblem(String scenario, int code, String detail) throws Exception {
        mvc.perform(get("/test/{scenario}", scenario))
                .andExpect(status().is(code))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").isNotEmpty())
                .andExpect(jsonPath("$.status").value(code))
                .andExpect(jsonPath("$.detail").value(detail))
                .andExpect(jsonPath("$.instance").value("/test/" + scenario))
                .andExpect(content().string(not(containsString("privado"))));
    }

    @Test
    void reportsInvalidFields() throws Exception {
        mvc.perform(post("/test").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].message").value("Campo obrigatório."));
    }

    @Test
    void hidesMalformedPayload() throws Exception {
        mvc.perform(post("/test").contentType(MediaType.APPLICATION_JSON).content("{privado"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(content().string(not(containsString("privado"))));
    }

    @Test
    void preservesAllowedMethods() throws Exception {
        mvc.perform(put("/test"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", containsString("POST")))
                .andExpect(jsonPath("$.status").value(405));
    }

    record Input(@NotBlank String name) {}

    @RestController
    static class Fixture {
        @PostMapping("/test")
        void validate(@Valid @RequestBody Input input) {}

        @GetMapping("/test/{scenario}")
        void fail(@PathVariable("scenario") String scenario) {
            throw switch (scenario) {
                case "missing" -> new ResourceNotFoundException("Projeto não encontrado.");
                case "duplicate" -> new ConflictException("Revisão já cadastrada.");
                case "business" -> new BusinessException("Projeto arquivado.");
                case "database" -> new DataIntegrityViolationException("SQL privado");
                default -> new IllegalArgumentException("detalhe privado");
            };
        }
    }
}
