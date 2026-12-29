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
package org.flowable.cmmn.test.el;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import org.flowable.cmmn.api.repository.CmmnDeployment;
import org.flowable.cmmn.test.FlowableCmmnTestCase;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.api.scope.ScopeTypes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests the failure of an instance that cannot continue because of the way its definition is modeled.
 */
class ExecutionFailureTest extends FlowableCmmnTestCase {

    @ParameterizedTest
    @ValueSource(strings = {
            "${'tomorrow'}",
            "PTomorrow",
            "${null}"
    })
    void invalidTimer(String expression) {
        assertFailure("""
                <timerEventListener id="element" name="Element">
                    <timerExpression><![CDATA[%s]]></timerExpression>
                </timerEventListener>
                """.formatted(expression), FlowableFailureCodes.EXECUTION_FAILED, FlowableFailureCodes.DETAIL_TIMER_INVALID,
                "The timer expression '" + expression + "' is not valid");
    }

    @Test
    void classNotFound() {
        assertClassNotFound("""
                <task id="element" name="Element" flowable:type="java" flowable:class="com.example.Missing"/>
                """);
        assertClassNotFound("""
                <humanTask id="element" name="Element">
                    <extensionElements>
                        <flowable:taskListener event="create" class="com.example.Missing"/>
                    </extensionElements>
                </humanTask>
                """);
        assertClassNotFound("""
                <humanTask id="element" name="Element">
                    <extensionElements>
                        <flowable:planItemLifecycleListener targetState="active" class="com.example.Missing"/>
                    </extensionElements>
                </humanTask>
                """);
    }

    protected void assertClassNotFound(String element) {
        assertFailure(element, FlowableFailureCodes.EXECUTION_FAILED, FlowableFailureCodes.DETAIL_CLASS_NOT_FOUND,
                "Class 'com.example.Missing' was not found");
    }

    @Test
    void syntaxErrorAtRuntimeHasTheLocation() {
        assertFailure("<task id=\"element\" name=\"Element\" flowable:type=\"java\" flowable:expression=\"${customer.\"/>",
                FlowableFailureCodes.EXPRESSION_FAILED, FlowableFailureCodes.DETAIL_EXPRESSION_SYNTAX,
                "Syntax error in expression '${customer.': unexpected end of the expression");
    }

    protected void assertFailure(String element, String failureCode, String detailCode, String message) {
        CmmnDeployment deployment = cmmnRepositoryService.createDeployment()
                .addString("case.cmmn", """
                        <definitions xmlns="http://www.omg.org/spec/CMMN/20151109/MODEL" xmlns:flowable="http://flowable.org/cmmn" targetNamespace="Examples">
                            <case id="failingCase" name="Failing case">
                                <casePlanModel id="planModel">
                                    <planItem id="planItem" definitionRef="element"/>
                        """ + element + "</casePlanModel></case></definitions>")
                .deploy();
        try {
            FlowableException exception = catchThrowableOfType(FlowableException.class,
                    () -> cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("failingCase").start());

            assertThat(exception).isExactlyInstanceOf(FlowableIllegalStateException.class);
            assertThat(exception.getFailureCode()).isEqualTo(failureCode);
            assertThat(exception.getFailureDetails()).singleElement().satisfies(detail -> {
                assertThat(detail.getCode()).isEqualTo(detailCode);
                assertThat(detail.getMessage()).isEqualTo(message);
                assertThat(detail.getDefinition().getId()).isEqualTo(cmmnRepositoryService.createCaseDefinitionQuery().singleResult().getId());
                assertThat(detail.getDefinition().getKey()).isEqualTo("failingCase");
                assertThat(detail.getDefinition().getName()).isEqualTo("Failing case");
                assertThat(detail.getDefinition().getType()).isEqualTo(ScopeTypes.CMMN);
                assertThat(detail.getElement().getId()).isEqualTo("element");
                assertThat(detail.getElement().getName()).isEqualTo("Element");
            });
        } finally {
            cmmnRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }
}
