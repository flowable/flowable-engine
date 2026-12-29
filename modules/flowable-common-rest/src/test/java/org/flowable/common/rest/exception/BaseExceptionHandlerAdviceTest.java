/* Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.flowable.common.rest.exception;

import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.flowable.common.engine.api.FlowableConflictException;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDefinition;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableFailureElement;
import org.flowable.common.engine.api.FlowableForbiddenException;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.flowable.common.engine.api.FlowableOptimisticLockingException;
import org.flowable.common.engine.api.FlowableTaskAlreadyClaimedException;
import org.flowable.common.engine.api.delegate.BusinessError;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.ConversionNotSupportedException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * @author Filip Hrisafov
 */
class BaseExceptionHandlerAdviceTest {

    protected BaseExceptionHandlerAdvice handlerAdvice = new BaseExceptionHandlerAdvice();
    protected TestController testController = new TestController();

    protected MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(testController)
                .setControllerAdvice(handlerAdvice)
                .build();
    }

    @AfterEach
    void tearDown() {
        handlerAdvice.setSendFullErrorException(true);
    }

    @Test
    void handleFlowableContentNotSupportedException() throws Exception {
        testController.exceptionSupplier = () -> new FlowableContentNotSupportedException("test content not supported");

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isUnsupportedMediaType())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Content is not supported',"
                        + "  exception: 'test content not supported'"
                        + "}");

    }

    @Test
    void handleFlowableContentNotSupportedExceptionWithoutSendFullErrorException() throws Exception {
        testController.exceptionSupplier = () -> new FlowableContentNotSupportedException("other test content not supported");
        handlerAdvice.setSendFullErrorException(false);

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isUnsupportedMediaType())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Content is not supported',"
                        + "  exception: 'other test content not supported'"
                        + "}");

    }

    @Test
    void handleFlowableConflictException() throws Exception {
        testController.exceptionSupplier = () -> new FlowableConflictException("process already exists");

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isConflict())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Conflict',"
                        + "  exception: 'process already exists'"
                        + "}");

    }

    @Test
    void handleFlowableConflictExceptionWithoutSendFullErrorException() throws Exception {
        testController.exceptionSupplier = () -> new FlowableConflictException("task already exists");
        handlerAdvice.setSendFullErrorException(false);

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isConflict())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Conflict',"
                        + "  exception: 'task already exists'"
                        + "}");

    }

    @Test
    @SuppressWarnings("deprecation")
    void handleDeprecatedRestConflictException() throws Exception {
        testController.exceptionSupplier = () -> new org.flowable.common.rest.exception.FlowableConflictException("process already exists");

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isConflict())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Conflict',"
                        + "  exception: 'process already exists'"
                        + "}");
    }

    @Test
    void handleFlowableObjectNotException() throws Exception {
        testController.exceptionSupplier = () -> new FlowableObjectNotFoundException("process not found");

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isNotFound())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Not found',"
                        + "  exception: 'process not found'"
                        + "}");

    }

    @Test
    void handleFlowableObjectNotExceptionWithoutSendFullErrorException() throws Exception {
        testController.exceptionSupplier = () -> new FlowableObjectNotFoundException("task not found");
        handlerAdvice.setSendFullErrorException(false);

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isNotFound())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Not found',"
                        + "  exception: 'task not found'"
                        + "}");

    }

    @Test
    void handleFlowableForbiddenException() throws Exception {
        testController.exceptionSupplier = () -> new FlowableForbiddenException("no access to process");

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isForbidden())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Forbidden',"
                        + "  exception: 'no access to process'"
                        + "}");

    }

    @Test
    void handleFlowableForbiddenExceptionWithoutSendFullErrorException() throws Exception {
        testController.exceptionSupplier = () -> new FlowableForbiddenException("no access to task");
        handlerAdvice.setSendFullErrorException(false);

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isForbidden())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Forbidden',"
                        + "  exception: 'no access to task'"
                        + "}");

    }

    @Test
    void handleFlowableIllegalArgumentException() throws Exception {
        testController.exceptionSupplier = () -> new FlowableIllegalArgumentException("process name is mandatory");

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Bad request',"
                        + "  exception: 'process name is mandatory'"
                        + "}");

    }

    @Test
    void handleFlowableIllegalArgumentExceptionWithoutSendFullErrorException() throws Exception {
        testController.exceptionSupplier = () -> new FlowableIllegalArgumentException("task name is mandatory");
        handlerAdvice.setSendFullErrorException(false);

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Bad request',"
                        + "  exception: 'task name is mandatory'"
                        + "}");

    }

    @Test
    void handleFlowableIllegalStateException() throws Exception {
        testController.exceptionSupplier = () -> new FlowableIllegalStateException("process not active");

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Bad request',"
                        + "  exception: 'process not active'"
                        + "}");

    }

    @Test
    void handleFlowableIllegalStateExceptionWithoutSendFullErrorException() throws Exception {
        testController.exceptionSupplier = () -> new FlowableIllegalStateException("task not active");
        handlerAdvice.setSendFullErrorException(false);

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Bad request',"
                        + "  exception: 'task not active'"
                        + "}");

    }

    @Test
    void handleFlowableTaskAlreadyClaimedException() throws Exception {
        testController.exceptionSupplier = () -> new FlowableTaskAlreadyClaimedException("task-1", "tester");

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isConflict())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Task was already claimed',"
                        + "  exception: \"Task 'task-1' is already claimed by someone else.\""
                        + "}");

    }

    @Test
    void handleFlowableTaskAlreadyClaimedExceptionWithoutSendFullErrorException() throws Exception {
        testController.exceptionSupplier = () -> new FlowableTaskAlreadyClaimedException("task-2", "tester");
        handlerAdvice.setSendFullErrorException(false);

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isConflict())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Task was already claimed',"
                        + "  exception: \"Task 'task-2' is already claimed by someone else.\""
                        + "}");

    }

    @Test
    void handleFlowableOptimisticLockingException() throws Exception {
        testController.exceptionSupplier = () -> new FlowableOptimisticLockingException("VariableInstanceEntity[id=1, name=email, textValue=john@acme.com] was updated by another transaction concurrently");
        handlerAdvice.setSendFullErrorException(false);

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isConflict())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Conflict',"
                        + "  exception: 'The entity was updated by another transaction concurrently'"
                        + "}");
    }

    @Test
    void requestParameterOfTheWrongType() throws Exception {
        String body = mockMvc.perform(get("/typed").param("cascade", "abc"))
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Bad request',"
                        + "  exception: \"Invalid value for parameter 'cascade'\""
                        + "}");
    }

    @Test
    void conversionThatIsNotSupportedIsAnInternalServerError() throws Exception {
        testController.exceptionSupplier = () -> new ConversionNotSupportedException("test", TestController.class, null);

        mockMvc.perform(get("/"))
                .andExpect(status().isInternalServerError());
    }

    @Test
    void requestBodyThatCannotBeRead() throws Exception {
        mockMvc.perform(post("/body").contentType(MediaType.APPLICATION_JSON).content("{ \"name\": "))
                .andExpect(status().isBadRequest());
    }

    @Test
    void responseThatCannotBeWrittenIsAnInternalServerError() throws Exception {
        testController.exceptionSupplier = () -> new HttpMessageNotWritableException("Could not write JSON");

        mockMvc.perform(get("/"))
                .andExpect(status().isInternalServerError());
    }

    @Test
    void handleUnknownException() throws Exception {
        testController.exceptionSupplier = () -> new RuntimeException("Some unknown message");

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isInternalServerError())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Internal server error',"
                        + "  exception: 'Some unknown message'"
                        + "}");

    }

    @Test
    void handleUnknownExceptionWithoutSendFullErrorException() throws Exception {
        testController.exceptionSupplier = () -> new RuntimeException("Some unknown message");
        handlerAdvice.setSendFullErrorException(false);

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isInternalServerError())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Internal server error',"
                        + "  exception: '${json-unit.any-string}'"
                        + "}");
        assertThatJson(body)
                .inPath("exception").asString().startsWith("Error with ID: ");
    }

    @Test
    void unknownEndpointHasFailureCode() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/app/unknown");

        assertUnknownEndpoint(new NoHandlerFoundException("POST", "/app/unknown", new HttpHeaders()), request);
        assertUnknownEndpoint(new NoResourceFoundException(HttpMethod.POST, "/app/unknown", "unknown"), request);
    }

    protected void assertUnknownEndpoint(Exception exception, MockHttpServletRequest request) {
        ResponseEntity<ErrorInfo> response = handlerAdvice.handleOtherException(exception, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThatJson(response.getBody())
                .isEqualTo("{"
                        + "  message: 'Not Found',"
                        + "  exception: 'No endpoint POST /app/unknown.',"
                        + "  failureCode: 'ENDPOINT_NOT_FOUND'"
                        + "}");
    }

    @Test
    void notFoundOfControllerHasNoFailureCode() throws Exception {
        testController.exceptionSupplier = () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such report");

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isNotFound())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Not Found',"
                        + "  exception: 'No such report'"
                        + "}");
    }

    @Test
    void failureFieldsAreReturnedForClientErrors() throws Exception {
        testController.exceptionSupplier = () -> withFailureFields(new FlowableIllegalStateException("test"));
        handlerAdvice.setSendFullErrorException(false);

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Bad request',"
                        + "  exception: 'test',"
                        + "  failureCode: 'SCRIPT_FAILED',"
                        + "  failureDetails: [{"
                        + "    code: 'script-error', message: 'IBAN missing', line: 2, column: 14,"
                        + "    definition: { id: 'order:1:4', key: 'order', name: 'Order', type: 'bpmn' },"
                        + "    element: { id: 'calculatePrice', name: 'Calculate price' }"
                        + "  }]"
                        + "}");
    }

    @Test
    void nullFailureDetailPropertiesAreNotReturned() throws Exception {
        testController.exceptionSupplier = () -> {
            FlowableFailureDetail withoutLocation = new FlowableFailureDetail("script-error", null);
            FlowableFailureDetail partialLocation = new FlowableFailureDetail(null, null);
            partialLocation.setDefinition(new FlowableFailureDefinition("order:1:4", null, null, null));
            partialLocation.setElement(new FlowableFailureElement("calculatePrice", null));

            FlowableConflictException exception = new FlowableConflictException("test");
            exception.setFailureDetails(List.of(withoutLocation, partialLocation));
            return exception;
        };

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isConflict())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Conflict',"
                        + "  exception: 'test',"
                        + "  failureDetails: ["
                        + "    { code: 'script-error' },"
                        + "    { definition: { id: 'order:1:4' }, element: { id: 'calculatePrice' } }"
                        + "  ]"
                        + "}");
    }

    @Test
    void failureFieldsAreNotReturnedForInternalServerErrors() throws Exception {
        testController.exceptionSupplier = () -> withFailureFields(new FlowableException("test"));

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isInternalServerError())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Internal server error',"
                        + "  exception: 'test'"
                        + "}");
    }

    @Test
    void businessErrorReturnsOriginalMessage() throws Exception {
        testController.exceptionSupplier = () -> {
            BusinessError cause = new TestBusinessError("customerNotFound", "Customer not found");
            BusinessError exception = new TestBusinessError("unhandled", "No catching boundary event ...");
            exception.initCause(cause);
            return withFailureFields(exception);
        };

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Business error',"
                        + "  exception: 'Customer not found',"
                        + "  errorCode: 'customerNotFound',"
                        + "  failureCode: 'SCRIPT_FAILED',"
                        + "  failureDetails: [{"
                        + "    code: 'script-error', message: 'IBAN missing', line: 2, column: 14,"
                        + "    definition: { id: 'order:1:4', key: 'order', name: 'Order', type: 'bpmn' },"
                        + "    element: { id: 'calculatePrice', name: 'Calculate price' }"
                        + "  }]"
                        + "}");
    }

    @Test
    void businessErrorWithoutMessage() throws Exception {
        testController.exceptionSupplier = () -> {
            BusinessError exception = new TestBusinessError("unhandled", "No catching boundary event ...");
            exception.initCause(new TestBusinessError("customerNotFound"));
            return exception;
        };

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Business error',"
                        + "  exception: 'No catching boundary event ...',"
                        + "  errorCode: 'customerNotFound'"
                        + "}");
    }

    @Test
    void businessErrorWithCyclicCauseChain() {
        // Called directly, as Spring itself cannot resolve a handler for a cyclic cause chain
        BusinessError exception = new TestBusinessError("outer", "Outer");
        BusinessError cause = new TestBusinessError("inner", "Inner");
        exception.initCause(cause);
        cause.initCause(exception);

        ErrorInfo errorInfo = handlerAdvice.handleBusinessError(exception, new MockHttpServletRequest());

        assertThat(errorInfo.getErrorCode()).isEqualTo("inner");
        assertThat(errorInfo.getException()).isEqualTo("Inner");
    }

    @Test
    void businessErrorsWhichAreEqualAreAllVisited() {
        BusinessError exception = new EqualBusinessError("outer", "Outer");
        exception.initCause(new EqualBusinessError("inner", "Inner"));

        ErrorInfo errorInfo = handlerAdvice.handleBusinessError(exception, new MockHttpServletRequest());

        assertThat(errorInfo.getErrorCode()).isEqualTo("inner");
        assertThat(errorInfo.getException()).isEqualTo("Inner");
    }

    @Test
    void businessErrorInsideOtherExceptionIsNotUnwrapped() throws Exception {
        testController.exceptionSupplier = () -> new FlowableException("x", new TestBusinessError("customerNotFound", "Customer not found"));

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isInternalServerError())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Internal server error',"
                        + "  exception: 'x'"
                        + "}");
    }

    @Test
    void errorCodeOfWrappedUnhandledBusinessErrorIsReturned() throws Exception {
        testController.exceptionSupplier = () -> {
            FlowableIllegalStateException exception = new FlowableIllegalStateException("Customer not found",
                    new RuntimeException(new TestBusinessError("customerNotFound", "Customer not found")));
            exception.setFailureCode(FlowableFailureCodes.BUSINESS_ERROR_UNHANDLED);
            return exception;
        };

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isEqualTo("{"
                        + "  message: 'Business error',"
                        + "  exception: 'Customer not found',"
                        + "  errorCode: 'customerNotFound',"
                        + "  failureCode: 'BUSINESS_ERROR_UNHANDLED'"
                        + "}");
    }

    @Test
    void errorCodeIsNotReturnedForOtherFailuresCausedByBusinessError() throws Exception {
        testController.exceptionSupplier = () -> withFailureFields(new FlowableIllegalStateException("test",
                new TestBusinessError("customerNotFound", "Customer not found")));

        String body = mockMvc.perform(get("/"))
                .andExpect(status().isBadRequest())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThatJson(body)
                .isObject()
                .containsEntry("message", "Bad request")
                .doesNotContainKey("errorCode");
    }

    protected static <T extends FlowableException> T withFailureFields(T exception) {
        FlowableFailureDetail detail = new FlowableFailureDetail("script-error", "IBAN missing");
        detail.setLine(2);
        detail.setColumn(14);
        detail.setDefinition(new FlowableFailureDefinition("order:1:4", "order", "Order", "bpmn"));
        detail.setElement(new FlowableFailureElement("calculatePrice", "Calculate price"));
        exception.setFailureCode(FlowableFailureCodes.SCRIPT_FAILED);
        exception.setFailureDetails(List.of(detail));
        return exception;
    }

    protected static class EqualBusinessError extends TestBusinessError {

        private static final long serialVersionUID = 1L;

        protected EqualBusinessError(String errorCode, String message) {
            super(errorCode, message);
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof EqualBusinessError;
        }

        @Override
        public int hashCode() {
            return 1;
        }
    }

    protected static class TestBusinessError extends BusinessError {

        private static final long serialVersionUID = 1L;

        protected TestBusinessError(String errorCode) {
            super(errorCode);
        }

        protected TestBusinessError(String errorCode, String message) {
            super(errorCode, message);
        }

        @Override
        public void addAdditionalData(String name, Object value) {
        }
    }

    @RestController
    static class TestController {

        protected Supplier<RuntimeException> exceptionSupplier = () -> new RuntimeException("default exception");

        @GetMapping("/")
        public void execute() {
            throw exceptionSupplier.get();
        }

        @GetMapping("/typed")
        public void typed(@RequestParam("cascade") boolean cascade) {
        }

        @PostMapping("/body")
        public void body(@RequestBody Map<String, Object> body) {
        }

    }
}