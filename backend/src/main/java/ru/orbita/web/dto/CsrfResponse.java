package ru.orbita.web.dto;

import org.springframework.security.web.csrf.CsrfToken;

public record CsrfResponse(String parameterName, String headerName, String token) {
  public static CsrfResponse from(CsrfToken token) {
    return new CsrfResponse(token.getParameterName(), token.getHeaderName(), token.getToken());
  }
}
