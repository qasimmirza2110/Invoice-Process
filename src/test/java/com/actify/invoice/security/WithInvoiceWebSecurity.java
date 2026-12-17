package com.actify.invoice.security;

import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Loads the application's security filters and a temporary signing key for MVC tests. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Import({SecurityConfig.class, JwtTokenService.class, CurrentUserService.class,
        InvoiceAccessPolicy.class})
@TestPropertySource(properties = "invoice.jwt.secret=#{T(com.actify.invoice.security.TestLogins).TEST_SECRET}")
public @interface WithInvoiceWebSecurity {
}
