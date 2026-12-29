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
package org.flowable.engine.test.bpmn.scripttask;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.util.List;

import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.api.scope.ScopeTypes;
import org.flowable.common.engine.impl.scripting.JSR223FlowableScriptEngine;
import org.flowable.common.engine.impl.scripting.ScriptBindingsFactory;
import org.flowable.common.engine.impl.scripting.ScriptingEngines;
import org.flowable.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.flowable.engine.test.Deployment;
import org.flowable.engine.test.impl.CustomConfigurationFlowableTestCase;
import org.junit.jupiter.api.Test;

/**
 * Test for the failure information of a script when the configuration has its own {@link ScriptingEngines}.
 */
class CustomScriptingEnginesFailureTest extends CustomConfigurationFlowableTestCase {

    CustomScriptingEnginesFailureTest() {
        super(CustomScriptingEnginesFailureTest.class.getName());
    }

    @Override
    protected void configureConfiguration(ProcessEngineConfigurationImpl processEngineConfiguration) {
        processEngineConfiguration.setScriptingEngines(new ScriptingEngines(new JSR223FlowableScriptEngine(),
                new ScriptBindingsFactory(processEngineConfiguration, List.of())));
    }

    @Test
    @Deployment(resources = "org/flowable/engine/test/bpmn/scripttask/ScriptFailureTest.scriptThrowsIllegalArgument.bpmn20.xml")
    void failedScriptHasTheDefinitionAndTheElement() {
        FlowableException exception = catchThrowableOfType(FlowableException.class, () -> runtimeService.startProcessInstanceByKey("scriptProcess"));

        assertThat(exception).isExactlyInstanceOf(FlowableIllegalArgumentException.class);
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.SCRIPT_FAILED);
        assertThat(exception.getFailureDetails()).singleElement().satisfies(detail -> {
            assertThat(detail.getMessage()).isEqualTo("IBAN missing");
            assertThat(detail.getDefinition().getKey()).isEqualTo("scriptProcess");
            assertThat(detail.getDefinition().getType()).isEqualTo(ScopeTypes.BPMN);
            assertThat(detail.getElement().getId()).isEqualTo("scriptTask");
            assertThat(detail.getElement().getName()).isEqualTo("Run script");
        });
    }

}
