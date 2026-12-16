package com.otilm.common.credential.provider;

import com.otilm.api.exception.AlreadyExistException;
import com.otilm.api.exception.NotFoundException;
import com.otilm.api.exception.ValidationException;
import com.otilm.common.credential.provider.secret.api.v2.AttributeCallbackNotSupportedException;
import com.otilm.common.credential.provider.secret.api.v2.AttributeDefinitionNotFoundException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProblemDetailsHandlingAdviceTest {

    private final ProblemDetailsHandlingAdvice advice = new ProblemDetailsHandlingAdvice();

    @Test
    void attributeDefinitionNotFoundMapsTo404WithAttributeErrorCode() {
        UUID uuid = UUID.randomUUID();
        ProblemDetail problem = advice
                .handleAttributeDefinitionNotFound(new AttributeDefinitionNotFoundException(uuid));

        assertEquals(404, problem.getStatus());
        assertTrue(problem.getType().toString().endsWith("ATTRIBUTE_DEFINITION_NOT_FOUND"),
                "type must carry the ATTRIBUTE_DEFINITION_NOT_FOUND code, was " + problem.getType());
    }

    @Test
    void attributeCallbackNotSupportedMapsTo422WithValidationCode() {
        ProblemDetail problem = advice
                .handleAttributeCallbackNotSupported(new AttributeCallbackNotSupportedException(UUID.randomUUID()));

        assertEquals(422, problem.getStatus());
        assertTrue(problem.getType().toString().endsWith("VALIDATION_FAILED"),
                "type must carry the VALIDATION_FAILED code, was " + problem.getType());
    }

    @Test
    void connectorErrorsMapToTheirStatus() {
        assertEquals(422, advice.handleValidationException(new ValidationException("invalid")).getStatus());
        assertEquals(404, advice.handleNotFoundException(new NotFoundException("missing")).getStatus());
        assertEquals(501, advice.handleNotSupportedException(new UnsupportedOperationException("no")).getStatus());
        assertEquals(409, advice.handleAlreadyExistException(new AlreadyExistException("exists")).getStatus());
        assertEquals(500, advice.handleException(new IllegalStateException("boom")).getStatus());
    }
}
