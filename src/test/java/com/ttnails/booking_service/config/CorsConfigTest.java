package com.ttnails.booking_service.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CORS cho frontend deploy trên Vercel.
 *
 * <p>Kiểm tra {@code app.cors.allowed-origins} hỗ trợ wildcard preview
 * ({@code https://*.vercel.app}) và vẫn chặn origin lạ. Preflight là request
 * {@code OPTIONS} mà trình duyệt gửi trước {@code POST /bookings} (JSON + Authorization).</p>
 */
@SpringBootTest(properties = {
        "app.cors.allowed-origins=http://localhost:5173,https://*.vercel.app"
})
@AutoConfigureMockMvc
class CorsConfigTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    void preflightFromVercelPreviewIsAllowed() throws Exception {
        String origin = "https://ttnails-git-feature-abc123.vercel.app";

        MvcResult result = mockMvc.perform(options("/bookings")
                        .header("Origin", origin)
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "authorization,content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", origin))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"))
                .andReturn();

        assertThat(result.getResponse().getHeader("Access-Control-Allow-Methods"))
                .contains("POST");
    }

    @Test
    void preflightExposesContentDispositionForCsvDownload() throws Exception {
        mockMvc.perform(options("/reports/export")
                        .header("Origin", "https://ttnails-germany.vercel.app")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Expose-Headers", "Content-Disposition"));
    }

    @Test
    void preflightFromUnknownOriginIsRejected() throws Exception {
        mockMvc.perform(options("/bookings")
                        .header("Origin", "https://evil.example.com")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "authorization,content-type"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void simpleRequestFromLocalDevOriginIsAllowed() throws Exception {
        mockMvc.perform(get("/services")
                        .header("Origin", "http://localhost:5173"))
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
    }
}
