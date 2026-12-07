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
import java.text.ParseException;

@Component
@RequiredArgsConstructor
public class CustomJwtDecoder implements JwtDecoder {

    private final InvalidTokenRepository invalidTokenRepository;

    @Value("${JWT_SECRET_KEY}")
    private String secretKey;

    private NimbusJwtDecoder nimbusJwtDecoder;

    @PostConstruct
    public void init() {
        SecretKeySpec spec = new SecretKeySpec(secretKey.getBytes(), "HS512");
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
