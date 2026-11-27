package com.tecnofilm.gestiondocumental.dto.auth;

public record CsrfTokenResponse(
        String headerName,
        String parameterName,
        String token
) {
}
