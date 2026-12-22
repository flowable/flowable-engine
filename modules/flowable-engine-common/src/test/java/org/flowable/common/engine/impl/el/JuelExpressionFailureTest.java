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
package org.flowable.common.engine.impl.el;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.lang.reflect.Method;
import java.sql.SQLException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;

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
import org.flowable.common.engine.api.delegate.FlowableFunctionDelegate;
import org.flowable.common.engine.impl.failure.FailureDetailEnhancer;
import org.flowable.common.engine.impl.failure.FailureUtil;
import org.flowable.common.engine.impl.javax.el.ELException;
import org.flowable.common.engine.impl.javax.el.PropertyNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class JuelExpressionFailureTest {

    protected static final String CONTAINER = "VariableContainerWrapper[instanceId='null', scopeType='null', tenantId='null']";

    protected DefaultExpressionManager expressionManager;
    protected Map<String, Object> variables;

    @BeforeEach
    void setUp() {
        expressionManager = new DefaultExpressionManager(null);
        expressionManager.setFunctionDelegates(Collections.singletonList(new FailingFunctionDelegate()));
        expressionManager.setFailureDetailEnhancer((detail, variableContainer) -> {
            detail.setDefinition(new FlowableFailureDefinition(null, "testDefinition", null, null));
            detail.setElement(new FlowableFailureElement("testElement", null));
        });
        variables = new HashMap<>();
    }

    @Test
    void unknownProperty() {
        Throwable failure = getValueFailure("${customer.name}");

        assertExpressionFailure(failure, FlowableFailureCodes.DETAIL_EXPRESSION_UNKNOWN_PROPERTY,
                "Unknown property 'customer' used in expression '${customer.name}'");
        assertThat(failure).hasMessage("Unknown property used in expression: ${customer.name} with " + CONTAINER + " (property 'customer')");
    }

    @Test
    void unknownPropertyOfBean() {
        variables.put("bean", new ThrowingBean(null));

        Throwable failure = getValueFailure("${bean.missing}");

        assertExpressionFailure(failure, FlowableFailureCodes.DETAIL_EXPRESSION_UNKNOWN_PROPERTY,
                "Unknown property 'missing' used in expression '${bean.missing}'");
    }

    @Test
    void unknownPropertyOfRecord() {
        variables.put("person", new Person("kermit"));

        Throwable failure = getValueFailure("${person.missing}");

        assertExpressionFailure(failure, FlowableFailureCodes.DETAIL_EXPRESSION_UNKNOWN_PROPERTY,
                "Unknown property 'missing' used in expression '${person.missing}'");
    }

    @Test
    void unknownPropertyNameFromVariableIsNotExposed() {
        variables.put("bean", new ThrowingBean(null));
        variables.put("key", "john@acme.com");

        Throwable failure = getValueFailure("${bean[key]}");

        assertExpressionFailure(failure, FlowableFailureCodes.DETAIL_EXPRESSION_UNKNOWN_PROPERTY,
                "Unknown property used in expression '${bean[key]}'");
        assertThat(failure).hasMessage("Unknown property used in expression: ${bean[key]} with " + CONTAINER);
    }

    @Test
    void unknownMethod() {
        variables.put("bean", new ThrowingBean(null));

        Throwable failure = getValueFailure("${bean.missing()}");

        assertExpressionFailure(failure, FlowableFailureCodes.DETAIL_EXPRESSION_UNKNOWN_METHOD,
                "Unknown method 'missing' used in expression '${bean.missing()}'");
        assertThat(failure).hasMessage("Unknown method used in expression: ${bean.missing()} with " + CONTAINER + " (method 'missing')");
    }

    @Test
    void conversionFailureDoesNotContainTheValue() {
        variables.put("customer", "john@acme.com");

        Throwable failure = getValueFailure("${customer + 1}");

        assertExpressionFailure(failure, FlowableFailureCodes.DETAIL_EXPRESSION_EVALUATION,
                "Cannot convert String to Double in expression '${customer + 1}'");
        assertThat(failure).hasMessage("Error while evaluating expression: ${customer + 1} with " + CONTAINER);
    }

    @Test
    void evaluationFailureWithoutCause() {
        variables.put("customer", new Object());

        Throwable failure = getValueFailure("${-customer}");

        assertExpressionFailure(failure, FlowableFailureCodes.DETAIL_EXPRESSION_EVALUATION,
                "Error while evaluating expression '${-customer}'");
    }

    @Test
    void syntaxError() {
        assertSyntaxError("${customer.", "encountered the end of the expression, expected <IDENTIFIER>", 1, 12);
        assertSyntaxError("${price * (1 + tax}", "encountered '}', expected ')'", 1, 19);
        assertSyntaxError("${price > 10\n  ? 'high' 'low'}", "encountered 'low', expected ':'", 2, 12);
        assertSyntaxError("${'open}", "encountered unterminated string, expected '", 1, 3);
    }

    protected void assertSyntaxError(String expression, String reason, int line, int column) {
        // The surrounding whitespace is not part of the expression that is parsed
        Throwable failure = catchThrowable(() -> expressionManager.createExpression("\n  " + expression + " "));

        assertThat(failure)
                .isExactlyInstanceOf(FlowableIllegalStateException.class)
                .hasMessageStartingWith("Error parsing expression: " + expression + ": ")
                .hasCauseInstanceOf(ELException.class);
        assertThat(((FlowableException) failure).getFailureCode()).isEqualTo(FlowableFailureCodes.EXPRESSION_FAILED);
        assertThat(((FlowableException) failure).getFailureDetails())
                .singleElement()
                .satisfies(detail -> {
                    assertThat(detail.getCode()).isEqualTo(FlowableFailureCodes.DETAIL_EXPRESSION_SYNTAX);
                    assertThat(detail.getMessage()).isEqualTo("Syntax error in expression '" + expression + "': " + reason);
                    assertThat(detail.getLine()).isEqualTo(line);
                    assertThat(detail.getColumn()).isEqualTo(column);
                    assertThat(detail.getDefinition()).isNull();
                    assertThat(detail.getElement()).isNull();
                });
    }

    static Stream<FlowableException> clientExceptions() {
        return Stream.of(
                new FlowableIllegalArgumentException("No price list"),
                new FlowableIllegalStateException("No price list"),
                new FlowableObjectNotFoundException("No price list"),
                new FlowableForbiddenException("No price list"),
                new FlowableTaskAlreadyClaimedException("taskId", "kermit")
        );
    }

    @ParameterizedTest
    @MethodSource("clientExceptions")
    void invokedCodeThrowsClientException(FlowableException exception) {
        variables.put("bean", new ThrowingBean(exception));

        Throwable failure = getValueFailure("${bean.call()}");

        assertExpressionFailure(failure, FlowableFailureCodes.DETAIL_EXPRESSION_INVOCATION_FAILED, exception.getMessage());
        assertThat(failure)
                .hasMessage("Error while evaluating expression: ${bean.call()} with " + CONTAINER + ": " + exception.getMessage())
                .hasRootCause(exception);
    }

    @Test
    void invokedCodeThrowsClientExceptionWithoutMessage() {
        variables.put("bean", new ThrowingBean(new FlowableObjectNotFoundException(String.class)));

        Throwable failure = getValueFailure("${bean.call()}");

        assertExpressionFailure(failure, FlowableFailureCodes.DETAIL_EXPRESSION_INVOCATION_FAILED,
                "Error while evaluating expression '${bean.call()}'");
        assertThat(failure).hasMessage("Error while evaluating expression: ${bean.call()} with " + CONTAINER);
    }

    @Test
    void invokedCodeThrowsExceptionWithFailureCode() {
        FlowableException exception = new FlowableException("already structured");
        exception.setFailureCode("custom");
        variables.put("bean", new ThrowingBean(exception));

        assertThat(getValueFailure("${bean.call()}")).isSameAs(exception);
        assertThat(exception.getFailureCode()).isEqualTo("custom");
        assertThat(exception.getFailureDetails()).isEmpty();
    }

    @Test
    void nestedExpressionFailureIsNotWrappedAgain() {
        FlowableException nested = (FlowableException) getValueFailure("${customer.name}");
        variables.put("bean", new ThrowingBean(nested));

        assertThat(getValueFailure("${bean.call()}")).isSameAs(nested);
    }

    @Test
    void invokedCodeThrowsBusinessError() {
        BusinessError error = new BusinessError("errorCode", "business error") {

            @Override
            public void addAdditionalData(String name, Object value) {
            }
        };
        variables.put("bean", new ThrowingBean(error));

        assertThat(getValueFailure("${bean.call()}")).isSameAs(error);
        assertThat(setValueFailure("${bean.value}", "test")).isSameAs(error);
        assertBusinessErrorFailure(error, "business error");
    }

    @Test
    void invokedCodeThrowsBusinessErrorWithoutMessage() {
        BusinessError error = new BusinessError("errorCode", "") {

            @Override
            public void addAdditionalData(String name, Object value) {
            }
        };
        variables.put("bean", new ThrowingBean(error));

        assertThat(getValueFailure("${bean.call()}")).isSameAs(error);
        assertBusinessErrorFailure(error, "Business error with code 'errorCode' thrown by expression '${bean.call()}'");
    }

    @Test
    void businessErrorWithoutLocationHasNoFailure() {
        BusinessError error = new BusinessError("errorCode", "business error") {

            @Override
            public void addAdditionalData(String name, Object value) {
            }
        };
        variables.put("bean", new ThrowingBean(error));
        expressionManager.setFailureDetailEnhancer(null);

        assertThat(getValueFailure("${bean.call()}")).isSameAs(error);
        assertThat(error.getFailureCode()).isNull();
        assertThat(error.getFailureDetails()).isEmpty();
    }

    @Test
    void failureOfInvokedCodeIsNotRelocated() {
        VariableContainerWrapper nestedContainer = new VariableContainerWrapper(Collections.emptyMap());
        FlowableException nested = (FlowableException) catchThrowable(
                () -> expressionManager.createExpression("${customer.name}").getValue(nestedContainer));
        variables.put("bean", new ThrowingBean(nested));
        VariableContainerWrapper container = new VariableContainerWrapper(variables);

        FlowableException failure = (FlowableException) catchThrowable(() -> expressionManager.createExpression("${bean.call()}").getValue(container));
        FailureDetailEnhancer enhancer = (detail, variableContainer) -> detail.setElement(new FlowableFailureElement("other", null));

        FailureUtil.relocateExpressionFailure(failure, container, container, enhancer);
        assertThat(failure.getFailureDetails().get(0).getElement().getId()).isEqualTo("testElement");

        FailureUtil.relocateExpressionFailure(failure, nestedContainer, container, enhancer);
        assertThat(failure.getFailureDetails().get(0).getElement().getId()).isEqualTo("other");
    }

    static Stream<RuntimeException> unexpectedExceptions() {
        return Stream.of(
                new IllegalStateException("unexpected"),
                new IllegalStateException("unexpected", new SQLException("connection lost")),
                // An ELException of the invoked code says nothing about this expression
                new ELException("unexpected"),
                new PropertyNotFoundException("unexpected"),
                // Only the exception thrown by the invoked code counts, not what it was caused by
                new IllegalStateException("unexpected", new FlowableIllegalArgumentException("nested")),
                new FlowableOptimisticLockingException("unexpected"),
                new FlowableException("x")
        );
    }

    @ParameterizedTest
    @MethodSource("unexpectedExceptions")
    void invokedCodeThrowsUnexpectedException(RuntimeException exception) {
        variables.put("bean", new ThrowingBean(exception));
        variables.put("exception", exception);
        variables.put("record", new ThrowingRecord(exception));

        assertUnexpectedFailure(getValueFailure("${bean.call()}"), "${bean.call()}", exception);
        assertUnexpectedFailure(getValueFailure("${bean.value}"), "${bean.value}", exception);
        assertUnexpectedFailure(getValueFailure("${record.exception}"), "${record.exception}", exception);
        assertUnexpectedFailure(getValueFailure("${test:fail(exception)}"), "${test:fail(exception)}", exception);
        assertUnexpectedFailure(setValueFailure("${bean.value}", "test"), "${bean.value}", exception);
    }

    @Test
    void resolverThrowsFlowableException() {
        FlowableException plain = new FlowableException("x");
        FlowableException client = new FlowableIllegalArgumentException("No price list");

        assertThat(getValueFailure(new ThrowingVariableContainer(plain))).isSameAs(plain);
        Throwable failure = getValueFailure(new ThrowingVariableContainer(client));
        assertExpressionFailure(failure, FlowableFailureCodes.DETAIL_EXPRESSION_INVOCATION_FAILED, "No price list");
        assertThat(failure).hasCause(client);
    }

    @Test
    void invokedCodeThrowsPlainFlowableException() {
        FlowableException exception = new FlowableException("x");
        variables.put("bean", new ThrowingBean(exception));

        assertUnexpectedFailure(getValueFailure("${bean.call()}"), "${bean.call()}", exception);
    }

    @Test
    void setValueOnUnknownProperty() {
        Throwable failure = setValueFailure("${missing.name}", "test");

        assertExpressionFailure(failure, FlowableFailureCodes.DETAIL_EXPRESSION_UNKNOWN_PROPERTY,
                "Unknown property 'missing' used in expression '${missing.name}'");
    }

    @Test
    void setValueOnUnknownVariable() {
        Throwable failure = setValueFailure("${missing}", "test");

        assertExpressionFailure(failure, FlowableFailureCodes.DETAIL_EXPRESSION_EVALUATION,
                "Error while evaluating expression '${missing}'");
    }

    @Test
    void setValueOnReadOnlyProperty() {
        variables.put("person", new Person("kermit"));

        Throwable failure = setValueFailure("${person.name}", "john@acme.com");

        assertExpressionFailure(failure, FlowableFailureCodes.DETAIL_EXPRESSION_EVALUATION,
                "Error while evaluating expression '${person.name}'");
    }

    @Test
    void setValueWithConversionFailure() {
        variables.put("bean", new ThrowingBean(null));

        Throwable failure = setValueFailure("${bean.number}", "john@acme.com");

        assertExpressionFailure(failure, FlowableFailureCodes.DETAIL_EXPRESSION_EVALUATION,
                "Cannot convert String to Integer in expression '${bean.number}'");
    }

    protected Throwable getValueFailure(String expression) {
        return catchThrowable(() -> expressionManager.createExpression(expression).getValue(new VariableContainerWrapper(variables)));
    }

    protected Throwable getValueFailure(VariableContainerWrapper variableContainer) {
        return catchThrowable(() -> expressionManager.createExpression("${customer}").getValue(variableContainer));
    }

    protected Throwable setValueFailure(String expression, Object value) {
        return catchThrowable(() -> expressionManager.createExpression(expression).setValue(value, new VariableContainerWrapper(variables)));
    }

    protected void assertBusinessErrorFailure(BusinessError error, String detailMessage) {
        assertThat(error.getFailureCode()).isEqualTo(FlowableFailureCodes.BUSINESS_ERROR_UNHANDLED);
        assertThat(error.getFailureDetails())
                .singleElement()
                .satisfies(detail -> {
                    assertThat(detail.getCode()).isEqualTo(FlowableFailureCodes.DETAIL_BUSINESS_ERROR_UNHANDLED);
                    assertThat(detail.getMessage()).isEqualTo(detailMessage);
                    assertThat(detail.getDefinition().getKey()).isEqualTo("testDefinition");
                    assertThat(detail.getElement().getId()).isEqualTo("testElement");
                });
    }

    protected void assertExpressionFailure(Throwable failure, String detailCode, String detailMessage) {
        assertThat(failure)
                .isExactlyInstanceOf(FlowableIllegalStateException.class)
                .hasMessageNotContaining("john@acme.com");
        assertThat(((FlowableException) failure).getFailureCode()).isEqualTo(FlowableFailureCodes.EXPRESSION_FAILED);
        assertThat(((FlowableException) failure).getFailureDetails())
                .singleElement()
                .satisfies(detail -> {
                    assertThat(detail.getCode()).isEqualTo(detailCode);
                    assertThat(detail.getMessage()).isEqualTo(detailMessage);
                    assertThat(detail.getDefinition().getKey()).isEqualTo("testDefinition");
                    assertThat(detail.getElement().getId()).isEqualTo("testElement");
                });
    }

    protected void assertUnexpectedFailure(Throwable failure, String expression, Throwable exception) {
        assertThat(failure)
                .isExactlyInstanceOf(FlowableException.class)
                .hasMessage("Error while evaluating expression: " + expression + " with " + CONTAINER);
        assertThat(failure.getCause()).isInstanceOf(ELException.class);
        assertThat(failure.getCause().getCause()).isSameAs(exception);
        assertThat(((FlowableException) failure).getFailureCode()).isNull();
        assertThat(((FlowableException) failure).getFailureDetails()).isEmpty();
    }

    protected static class ThrowingVariableContainer extends VariableContainerWrapper {

        protected final RuntimeException exception;

        protected ThrowingVariableContainer(RuntimeException exception) {
            super(null);
            this.exception = exception;
        }

        @Override
        public boolean hasVariable(String variableName) {
            throw exception;
        }
    }

    public static class ThrowingBean {

        protected final RuntimeException exception;

        public ThrowingBean(RuntimeException exception) {
            this.exception = exception;
        }

        public Object call() {
            throw exception;
        }

        public Object getValue() {
            throw exception;
        }

        public void setValue(Object value) {
            throw exception;
        }

        public void setNumber(Integer number) {
        }
    }

    public record Person(String name) {

    }

    public record ThrowingRecord(RuntimeException exception) {

        @Override
        public RuntimeException exception() {
            throw exception;
        }
    }

    public static class FailingFunctionDelegate implements FlowableFunctionDelegate {

        @Override
        public String prefix() {
            return "test";
        }

        @Override
        public String localName() {
            return "fail";
        }

        @Override
        public Method functionMethod() throws NoSuchMethodException {
            return FailingFunctionDelegate.class.getMethod("fail", RuntimeException.class);
        }

        public static Object fail(RuntimeException exception) {
            throw exception;
        }
    }
}
