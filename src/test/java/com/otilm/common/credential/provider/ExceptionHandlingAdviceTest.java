package com.otilm.common.credential.provider;

import com.otilm.api.exception.AlreadyExistException;
import com.otilm.api.exception.NotDeletableException;
import com.otilm.api.exception.NotFoundException;
import com.otilm.api.exception.ValidationError;
import com.otilm.api.exception.ValidationException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExceptionHandlingAdviceTest {

    private final ExceptionHandlingAdvice advice = new ExceptionHandlingAdvice();

    @Test
    void resourceErrorsKeepTheirMessage() {
        assertTrue(advice
                .handleNoResourceFoundException(new NoResourceFoundException(HttpMethod.GET, "/missing", "missing"))
                .getMessage()
                .contains("missing"));
        assertEquals("not found", advice.handleNotFoundException(new NotFoundException("not found")).getMessage());
        assertEquals("exists", advice.handleAlreadyExistException(new AlreadyExistException("exists")).getMessage());
        assertTrue(advice
                .handleNotDeletableException(new NotDeletableException("Secret", "in use"))
                .getMessage()
                .contains("in use"));
        assertEquals("unreadable",
                advice.handleMessageNotReadable(new HttpMessageNotReadableException("unreadable", null)).getMessage());
    }

    @Test
    void validationErrorsListTheirDescriptions() {
        List<String> errors = advice
                .handleValidationException(new ValidationException(ValidationError.create("name is required")));

        assertEquals(List.of("name is required"), errors);
    }

    @Test
    void unexpectedErrorsHideTheirMessage() {
        assertEquals("Internal server error.",
                advice.handleException(new IllegalStateException("secret detail")).getMessage());
    }
}
