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

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;

import org.flowable.cmmn.api.repository.CmmnDeployment;
import org.flowable.cmmn.api.runtime.CaseInstance;
import org.flowable.cmmn.engine.impl.behavior.impl.http.handler.ClassDelegateHttpHandler;
import org.flowable.cmmn.engine.impl.listener.ScriptTypeTaskListener;
import org.flowable.cmmn.engine.impl.task.TaskHelper;
import org.flowable.cmmn.test.eventregistry.FlowableEventRegistryCmmnTestCase;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.api.variable.VariableContainer;
import org.flowable.common.engine.impl.el.FixedValue;
import org.flowable.eventregistry.api.EventDeployment;
import org.flowable.job.api.Job;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Tests that an element with a configuration that cannot be used is a client error, and that the message does not contain the resolved values.
 */
class ModelConfigurationFailureTest extends FlowableEventRegistryCmmnTestCase {

    protected static final String VALUE = "john@acme.com";

    @AfterEach
    void removeDeployments() {
        for (CmmnDeployment deployment : cmmnRepositoryService.createDeploymentQuery().list()) {
            cmmnRepositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    @Test
    void timeCycleOfEngineConfigurationIsNotValid() {
        String initialHistoryCleaning = cmmnEngineConfiguration.getHistoryCleaningTimeCycleConfig();
        try {
            cmmnEngineConfiguration.setHistoryCleaningTimeCycleConfig("every day");
            assertThatThrownBy(() -> cmmnManagementService.handleHistoryCleanupTimerJob())
                    .isExactlyInstanceOf(FlowableException.class)
                    .hasMessage("The time cycle 'every day' of the engine configuration property historyCleaningTimeCycleConfig is not valid");
        } finally {
            cmmnEngineConfiguration.setHistoryCleaningTimeCycleConfig(initialHistoryCleaning);
        }
    }

    @Test
    void invalidConfiguration() {
        assertAll(
                () -> assertInvalidConfiguration("<task id='element' flowable:type='external-worker'/>", "no topic expression configured for PlanItemInstance"),
                () -> assertInvalidConfiguration("<task id='element' flowable:type='external-worker' flowable:topic='${blank}'/>",
                        "Expression ${blank} did not evaluate to a valid value (non empty String) for PlanItemInstance"),
                () -> assertInvalidConfiguration("<task id='element' flowable:type='send-event'/>", "No event key configured for element for PlanItemInstance"),
                () -> assertInvalidConfiguration("<caseTask id='element'/>", "Could not start case instance: no case reference defined in PlanItemInstance"),
                () -> assertInvalidConfiguration("<eventListener id='element'><extensionElements><flowable:eventType>${null}</flowable:eventType></extensionElements></eventListener>",
                        "Could not resolve key from expression: ${null} for PlanItemInstance"),
                () -> assertInvalidConfiguration("<task id='element' flowable:type='casePage' flowable:assignee='${null}'/>",
                        "Unable to resolve expression value for ${null} in PlanItemInstance"),
                () -> assertInvalidConfiguration("<stage id='element' flowable:includeInStageOverview='${value}'><planItem id='inner' definitionRef='innerTask'/><humanTask id='innerTask'/></stage>",
                        "Include in stage overview expression does not resolve to a boolean value ${value} for "),
                () -> assertInvalidConfiguration("<humanTask id='element' flowable:dueDate='${value}'/>", "The due date is not a valid date or duration: ${value} for PlanItemInstance"),
                () -> assertInvalidConfiguration("<task id='element' flowable:type='script' flowable:scriptFormat='groovy'><extensionElements>"
                        + "<flowable:in source='value' target='quantity' targetType='integer'/><flowable:field name='script'><string>1</string></flowable:field></extensionElements></task>",
                        "Cannot convert value of type java.lang.String to Integer: in parameter with source 'value' and target 'quantity' for PlanItemInstance")
        );
    }

    protected void assertInvalidConfiguration(String element, String message) {
        deploy("<planItem id='planItem' definitionRef='element'/>" + element);
        try {
            assertThatThrownBy(this::startCase)
                    .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                    .hasMessageStartingWith(message)
                    .hasMessageNotContaining(VALUE);
        } finally {
            removeDeployments();
        }
    }

    @Test
    void scriptTaskListenerWithoutScriptOrLanguage() {
        assertThatThrownBy(() -> new ScriptTypeTaskListener(new FixedValue("groovy"), null).notify(null))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("The field 'script' should be set on the TaskListener");
        assertThatThrownBy(() -> new ScriptTypeTaskListener(null, new FixedValue("1")).notify(null))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("The field 'language' should be set on the TaskListener");
    }

    @Test
    void newTimerDateIsNotValid() {
        deploy("<planItem id='planItem' definitionRef='element'/><planItem id='planItem2' definitionRef='other'/><humanTask id='other'/>"
                + "<timerEventListener id='element'><timerExpression>PT1H</timerExpression></timerEventListener>");
        startCase();
        Job timer = cmmnManagementService.createTimerJobQuery().singleResult();

        assertThatThrownBy(() -> cmmnManagementService.rescheduleTimeDateValueJob(timer.getId(), "P" + VALUE))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageStartingWith("The due date is not a valid date or duration for PlanItemInstance")
                .hasMessageNotContaining(VALUE);
        assertThatThrownBy(() -> cmmnManagementService.rescheduleTimeDateValueJob(timer.getId(), "R/" + VALUE))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageStartingWith("Failed to parse cron expression for PlanItemInstance")
                .hasMessageNotContaining(VALUE);
    }

    @Test
    void sendEventWithoutChannel() {
        EventDeployment eventDeployment = getEventRepositoryService().createEventModelBuilder()
                .key("customer")
                .resourceName("customer.event")
                .deploy();
        try {
            deploy("<planItem id='planItem' definitionRef='element'/><task id='element' flowable:type='send-event'><extensionElements><flowable:eventType>customer</flowable:eventType></extensionElements></task>");

            assertThatThrownBy(this::startCase)
                    .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                    .hasMessageStartingWith("No channel keys configured for PlanItemInstance")
                    .hasMessageNotContaining(VALUE);
        } finally {
            getEventRepositoryService().deleteDeployment(eventDeployment.getId());
        }
    }

    @Test
    void conditionIsNotBoolean() {
        deploy("""
                <planItem id="planItem" definitionRef="element">
                    <itemControl><manualActivationRule><condition>${5}</condition></manualActivationRule></itemControl>
                </planItem>
                <humanTask id="element"/>
                """);

        assertThatThrownBy(this::startCase)
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageStartingWith("Expression condition ${5} did not evaluate to a boolean value with ")
                .hasMessageNotContaining(VALUE);
    }

    @Test
    void stageOverviewIsNotBoolean() {
        deploy("""
                <planItem id="planItem" definitionRef="element"/>
                <stage id="element" flowable:includeInStageOverview="${included}">
                    <planItem id="inner" definitionRef="innerTask"/>
                    <humanTask id="innerTask"/>
                </stage>
                """);
        CaseInstance caseInstance = cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionKey("failingCase").variable("included", true).start();
        cmmnRuntimeService.setVariable(caseInstance.getId(), "included", VALUE);

        assertThatThrownBy(() -> cmmnRuntimeService.getStageOverview(caseInstance.getId()))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageStartingWith("Include in stage overview expression does not resolve to a boolean value ${included} for ")
                .hasMessageNotContaining(VALUE);
    }

    @Test
    void formFieldValidationIsNotBoolean() {
        assertThatThrownBy(() -> cmmnEngineConfiguration.getCommandExecutor().execute(commandContext -> TaskHelper.isFormFieldValidationEnabled(
                VariableContainer.empty(), cmmnEngineConfiguration, "${5}")))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageStartingWith("Unable to resolve formFieldValidationExpression to boolean value");
    }

    protected CaseInstance startCase() {
        return cmmnRuntimeService.createCaseInstanceBuilder()
                .caseDefinitionKey("failingCase")
                .variable("blank", "")
                .variable("value", VALUE)
                .start();
    }

    protected void deploy(String elements) {
        cmmnRepositoryService.createDeployment()
                .addString("case.cmmn", """
                        <definitions xmlns="http://www.omg.org/spec/CMMN/20151109/MODEL" xmlns:flowable="http://flowable.org/cmmn" targetNamespace="Examples">
                            <case id="failingCase">
                                <casePlanModel id="planModel">
                        """ + elements + "</casePlanModel></case></definitions>")
                .deploy();
    }

    @Test
    void httpHandlerClassNotFound() {
        assertThatThrownBy(() -> new ClassDelegateHttpHandler("com.example.Missing", null).handleHttpRequest(null, null, null))
                .isExactlyInstanceOf(FlowableIllegalStateException.class)
                .hasMessage("couldn't instantiate class com.example.Missing");
        assertThatThrownBy(() -> new ClassDelegateHttpHandler("com.example.Missing", null).handleHttpResponse(null, null))
                .isExactlyInstanceOf(FlowableIllegalStateException.class)
                .hasMessage("couldn't instantiate class com.example.Missing");
    }
}
