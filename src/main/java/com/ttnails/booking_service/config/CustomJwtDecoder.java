package com.ttnails.booking_service.config;

import com.nimbusds.jwt.SignedJWT;
import com.ttnails.booking_service.users.repository.InvalidTokenRepository;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;

@Component
@RequiredArgsConstructor
public class CustomJwtDecoder implements JwtDecoder {

    private final InvalidTokenRepository invalidTokenRepository;

    @Value("${JWT_SECRET_KEY}")
    private String secretKey;

    private NimbusJwtDecoder nimbusJwtDecoder;

    /** HS512 cần khoá >= 512 bit = 64 byte; ngắn hơn thì fail-fast lúc khởi động. */
    private static final int MIN_SECRET_BYTES = 64;

    /**
     * Fail-fast khi thiếu/ngắn {@code JWT_SECRET_KEY}.
     *
     * <p>Production/Render phải set env; nếu không app sẽ chết ngay thay vì chạy với
     * secret rỗng rồi lỗi 500 mỗi lần verify token. Không log giá trị secret.</p>
     */
    @PostConstruct
    public void init() {
        if (secretKey == null || secretKey.isBlank()) {
            throw new IllegalStateException(
                    "JWT_SECRET_KEY must be set (>= 64 bytes for HS512). Set it as an environment variable.");
        }
        byte[] keyBytes = secretKey.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET_KEY is too short: " + keyBytes.length + " bytes, need >= "
                            + MIN_SECRET_BYTES + " for HS512. Generate one with: openssl rand -base64 64");
        }
        SecretKeySpec spec = new SecretKeySpec(keyBytes, "HS512");
        nimbusJwtDecoder = NimbusJwtDecoder
                .withSecretKey(spec)
                .macAlgorithm(MacAlgorithm.HS512)
                .build();
    }

    /**
     * Token không hợp lệ/đã thu hồi phải ném {@link BadJwtException} để
     * {@code JwtAuthenticationProvider} đổi thành {@code InvalidBearerTokenException}
     * → entry point trả {@code 401} đúng envelope.
     *
     * <p>Nếu ném {@link JwtException} chung, provider bọc thành
     * {@code AuthenticationServiceException} và filter mặc định rethrow → HTTP 500
     * (không có envelope). Lỗi hạ tầng (DB) vẫn phải là 5xx nên giữ {@link JwtException}.</p>
     */
    @Override
    public Jwt decode(String token) throws JwtException {
        String jwtId;
        try {
            SignedJWT signedJWT = SignedJWT.parse(token);
            jwtId = signedJWT.getJWTClaimsSet().getJWTID();
        } catch (ParseException ex) {
            throw new BadJwtException("Malformed token", ex);
        }
        if (jwtId == null || jwtId.isBlank()) {
            throw new BadJwtException("Token has no jti");
        }

        boolean revoked;
        try {
            revoked = invalidTokenRepository.existsById(jwtId);
        } catch (DataAccessException ex) {
            // Không kiểm tra được blacklist = lỗi hệ thống, không được biến thành 401.
            throw new JwtException("Could not check token revocation", ex);
        }
        if (revoked) {
            throw new BadJwtException("Token has been invalidated (logout).");
        }

        return nimbusJwtDecoder.decode(token);
    }
}
