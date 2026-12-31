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
package org.flowable.cmmn.test.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;

import org.flowable.cmmn.api.runtime.CaseInstance;
import org.flowable.cmmn.engine.test.CmmnDeployment;
import org.flowable.cmmn.test.FlowableCmmnTestCase;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.junit.jupiter.api.Test;

public class VariableNameLengthTest extends FlowableCmmnTestCase {

    protected static final String MAX_NAME = "n".repeat(255);
    protected static final String TOO_LONG_NAME = "n".repeat(256);
    protected static final String TOO_LONG_MESSAGE = "Variable name '" + MAX_NAME + "...' is longer than the maximum of 255 characters";

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/runtime/oneHumanTaskCase.cmmn")
    public void nameOfMaximumLengthIsAccepted() {
        CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("oneHumanTaskCase").start();

        cmmnRuntimeService.setVariable(caseInstance.getId(), MAX_NAME, "v");
        assertThat(cmmnRuntimeService.getVariable(caseInstance.getId(), MAX_NAME)).isEqualTo("v");

        cmmnRuntimeService.setVariable(caseInstance.getId(), MAX_NAME, "w");
        assertThat(cmmnRuntimeService.getVariable(caseInstance.getId(), MAX_NAME)).isEqualTo("w");
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/runtime/oneHumanTaskCase.cmmn")
    public void tooLongNameFailsWhenSet() {
        CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("oneHumanTaskCase").start();

        assertThatThrownBy(() -> cmmnRuntimeService.setVariable(caseInstance.getId(), TOO_LONG_NAME, "v"))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage(TOO_LONG_MESSAGE);
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/runtime/oneHumanTaskCase.cmmn")
    public void tooLongNameFailsAtStart() {
        assertThatThrownBy(() -> cmmnRuntimeService.createCaseInstanceBuilder()
                .caseDefinitionKey("oneHumanTaskCase")
                .variable(TOO_LONG_NAME, 1)
                .start())
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage(TOO_LONG_MESSAGE);
        assertThat(cmmnRuntimeService.createCaseInstanceQuery().count()).isZero();
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/runtime/oneHumanTaskCase.cmmn")
    public void nullNameFailsAtStart() {
        Map<String, Object> variables = new HashMap<>();
        variables.put(null, 1);

        assertThatThrownBy(() -> cmmnRuntimeService.createCaseInstanceBuilder()
                .caseDefinitionKey("oneHumanTaskCase")
                .variables(variables)
                .start())
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Variable name is null");
        assertThat(cmmnRuntimeService.createCaseInstanceQuery().count()).isZero();
    }

    @Test
    @CmmnDeployment(resources = "org/flowable/cmmn/test/runtime/oneHumanTaskCase.cmmn")
    public void tooLongAsyncNameFails() {
        CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("oneHumanTaskCase").start();

        assertThatThrownBy(() -> cmmnRuntimeService.setVariablesAsync(caseInstance.getId(), Map.of(TOO_LONG_NAME, 1)))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage(TOO_LONG_MESSAGE);
    }

}
