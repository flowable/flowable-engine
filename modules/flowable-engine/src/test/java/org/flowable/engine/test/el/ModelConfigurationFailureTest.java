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
package org.flowable.engine.test.el;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.flowable.bpmn.model.ImplementationType;
import org.flowable.bpmn.model.MapExceptionEntry;
import org.flowable.bpmn.model.VariableAggregationDefinition;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.api.variable.VariableContainer;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;
import org.flowable.engine.impl.bpmn.helper.ClassDelegateCollectionHandler;
import org.flowable.engine.impl.bpmn.helper.ErrorPropagation;
import org.flowable.engine.impl.bpmn.http.handler.ClassDelegateHttpHandler;
import org.flowable.engine.impl.util.TaskHelper;
import org.flowable.engine.impl.variable.BpmnAggregation;
import org.flowable.engine.migration.ActivityMigrationMapping;
import org.flowable.engine.repository.Deployment;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.engine.test.eventregistry.FlowableEventRegistryBpmnTestCase;
import org.flowable.eventregistry.api.EventDeployment;
import org.flowable.job.api.Job;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests that an element with a configuration that cannot be used is a client error, and that the message does not contain the resolved values.
 */
class ModelConfigurationFailureTest extends FlowableEventRegistryBpmnTestCase {

    protected static final String VALUE = "john@acme.com";

    @AfterEach
    void removeDeployments() {
        for (Deployment deployment : repositoryService.createDeploymentQuery().list()) {
            repositoryService.deleteDeployment(deployment.getId(), true);
        }
    }

    static Stream<Arguments> invalidConfigurations() {
        return Stream.of(
                arguments("<serviceTask id='task' flowable:type='external-worker' flowable:topic='${blank}'/>",
                        "Expression ${blank} did not evaluate to a valid value (non empty String) for Execution["),
                arguments("<receiveTask id='task'><extensionElements><flowable:eventType>${null}</flowable:eventType></extensionElements></receiveTask>",
                        "Could not resolve key for: ${null} for "),
                arguments("<serviceTask id='task' flowable:type='dmn'/>",
                        "decisionTableReferenceKey is a required field extension for the dmn task task in Execution["),
                arguments("<userTask id='task' flowable:dueDate='${value}'/>", "The due date is not a valid date or duration: ${value} for Execution["),
                arguments("<userTask id='task' flowable:dueDate='${value}' flowable:businessCalendarName='duration'/>",
                        "The due date is not a valid duration: ${value} for Execution["),
                arguments("<intermediateCatchEvent id='task'><timerEventDefinition flowable:businessCalendarName='duration'>"
                        + "<timeDuration>${value}</timeDuration></timerEventDefinition></intermediateCatchEvent>",
                        "The due date is not a valid duration: ${value} for Execution["),
                arguments("<userTask id='task' flowable:dueDate='PT1H' flowable:businessCalendarName='unknown'/>",
                        "Requested business calendar unknown does not exist"),
                arguments(mailTask("<flowable:field name='text' stringValue='Hello'/>"), "No recipient could be found for sending email for Execution["),
                arguments(mailTask("<flowable:field name='to' stringValue='kermit@example.com'/><flowable:field name='text' stringValue='Hello'/>"
                        + "<flowable:field name='charset' stringValue='unknown-charset'/>"), "The charset of the email is not supported for Execution["),
                arguments(mailTask("<flowable:field name='to' stringValue='kermit@example.com'/><flowable:field name='text' stringValue='Hello'/>"
                        + "<flowable:field name='attachments' expression='${number}'/>"), "Invalid attachment type: class java.lang.Integer for Execution[")
        );
    }

    static String mailTask(String fields) {
        return "<serviceTask id='task' flowable:type='mail'><extensionElements>" + fields + "</extensionElements></serviceTask>";
    }

    @ParameterizedTest
    @MethodSource("invalidConfigurations")
    void invalidConfiguration(String task, String message) {
        deploy(task);

        assertThatThrownBy(this::startProcess)
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageStartingWith(message)
                .hasMessageNotContaining(VALUE);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "${value}       | integer   | Cannot convert value of type java.lang.String to Integer",
            "${true}        | integer   | Cannot convert value of type java.lang.Boolean to Integer",
            "${value}       | long      | Cannot convert value of type java.lang.String to Long",
            "${true}        | long      | Cannot convert value of type java.lang.Boolean to Long",
            "${value}       | double    | Cannot convert value of type java.lang.String to Double",
            "${true}        | double    | Cannot convert value of type java.lang.Boolean to Double",
            "${number}      | boolean   | Cannot convert value of type java.lang.Integer to Boolean",
            "${value}       | date      | Cannot convert value of type java.lang.String to Date",
            "PT${value}     | date      | Cannot convert value of type java.lang.String to Date",
            "${number}      | date      | Cannot convert value of type java.lang.Integer to Date",
            "${value}       | localDate | Cannot convert value of type java.lang.String to LocalDate",
            "PT${value}     | localDate | Cannot convert value of type java.lang.String to LocalDate",
            "${number}      | localDate | Cannot convert value of type java.lang.Integer to LocalDate",
            "${value}       | json      | Cannot convert value of type java.lang.String to JSON object",
            "&quot;${value}&quot; | json | JSON string does not represent an object",
            "${number}      | json      | Cannot convert value of type java.lang.Integer to JSON object",
            "${value}       | array     | Cannot convert value of type java.lang.String to JSON array",
            "&quot;${value}&quot; | array | JSON string does not represent an array",
            "${number}      | array     | Cannot convert value of type java.lang.Integer to JSON array",
            "${value}       | unknown   | Unsupported IO parameter type 'unknown'"
    })
    void valueOfInParameterCannotBeConverted(String source, String targetType, String message) {
        deploy("<scriptTask id='task' scriptFormat='groovy'><extensionElements><flowable:in sourceExpression='%s' target='converted' targetType='%s'/>"
                .formatted(source, targetType) + "</extensionElements><script>1</script></scriptTask>");

        assertThatThrownBy(this::startProcess)
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageStartingWith(message + ": in parameter with source '" + source.replace("&quot;", "\"") + "' and target 'converted' for Execution[")
                .hasMessageNotContaining(VALUE);
    }

    @Test
    void timeCycleOfEngineConfigurationIsNotValid() {
        String initialHistoryCleaning = processEngineConfiguration.getHistoryCleaningTimeCycleConfig();
        String initialBatchStatus = processEngineConfiguration.getBatchStatusTimeCycleConfig();
        try {
            processEngineConfiguration.setHistoryCleaningTimeCycleConfig("every day");
            assertThatThrownBy(() -> managementService.handleHistoryCleanupTimerJob())
                    .isExactlyInstanceOf(FlowableException.class)
                    .hasMessage("The time cycle 'every day' of the engine configuration property historyCleaningTimeCycleConfig is not valid")
                    .hasCauseInstanceOf(FlowableIllegalArgumentException.class);

            processEngineConfiguration.setBatchStatusTimeCycleConfig("every minute");
            deploy("<userTask id='task'/>");
            startProcess();
            ProcessInstance processInstance = runtimeService.createProcessInstanceQuery().singleResult();
            assertThatThrownBy(() -> processMigrationService.createProcessInstanceMigrationBuilder()
                    .migrateToProcessDefinition(processInstance.getProcessDefinitionId())
                    .batchMigrateProcessInstances(processInstance.getProcessDefinitionId()))
                    .isExactlyInstanceOf(FlowableException.class)
                    .hasMessage("The time cycle 'every minute' of the engine configuration property batchStatusTimeCycleConfig is not valid");
        } finally {
            processEngineConfiguration.setHistoryCleaningTimeCycleConfig(initialHistoryCleaning);
            processEngineConfiguration.setBatchStatusTimeCycleConfig(initialBatchStatus);
        }
    }

    @Test
    void newDueDateOfMigrationIsNotADate() {
        deploy("<userTask id='task'/>");
        startProcess();
        ProcessInstance processInstance = runtimeService.createProcessInstanceQuery().singleResult();

        assertThatThrownBy(() -> processMigrationService.createProcessInstanceMigrationBuilder()
                .migrateToProcessDefinition(processInstance.getProcessDefinitionId())
                .addActivityMigrationMapping(ActivityMigrationMapping.createMappingFor("task", "task").withNewDueDate(VALUE))
                .migrate(processInstance.getId()))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageStartingWith("The due date is not a valid date or duration for Execution[")
                .hasMessageContaining("activity 'task'")
                .hasMessageNotContaining(VALUE);
    }

    @Test
    void sendEventWithoutChannel() {
        EventDeployment eventDeployment = getEventRepositoryService().createEventModelBuilder()
                .key("customer")
                .resourceName("customer.event")
                .deploy();
        try {
            deploy("<serviceTask id='task' flowable:type='send-event'><extensionElements><flowable:eventType>customer</flowable:eventType><flowable:sendSynchronously>true</flowable:sendSynchronously></extensionElements></serviceTask>");

            assertThatThrownBy(this::startProcess)
                    .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                    .hasMessageStartingWith("No channel keys configured for Execution[")
                    .hasMessageNotContaining(VALUE);
        } finally {
            getEventRepositoryService().deleteDeployment(eventDeployment.getId());
        }
    }

    @Test
    void classWithoutPublicConstructorWithoutArguments() {
        deploy("<serviceTask id='task' flowable:class='" + ArgumentDelegate.class.getName() + "'/>");

        assertThatThrownBy(this::startProcess)
                .isExactlyInstanceOf(FlowableIllegalStateException.class)
                .hasMessage("couldn't instantiate class " + ArgumentDelegate.class.getName())
                .hasCauseInstanceOf(NoSuchMethodException.class);
    }

    @Test
    void endDateOfTimerCannotBeParsed() {
        deploy("""
                <userTask id="task"/>
                <boundaryEvent id="timer" attachedToRef="task" cancelActivity="false"><timerEventDefinition>
                    <timeCycle flowable:endDate="${end}">R3/PT1H</timeCycle>
                </timerEventDefinition></boundaryEvent>
                """);
        runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("failingProcess")
                .variable("end", "john@acme.com")
                .start();
        Job timer = managementService.createTimerJobQuery().singleResult();
        managementService.moveTimerToExecutableJob(timer.getId());

        assertThatThrownBy(() -> managementService.executeJob(timer.getId()))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageStartingWith("The end date is not a valid date: ${end} of timer 'timer' for Execution[")
                .hasMessageNotContaining("john@acme.com");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "tomorrow | The end date is not a valid date: tomorrow of timer 'timerStart' for ",
            "${5}     | Timer 'timerStart' in "
    })
    void endDateOfStartTimerIsNotValid(String endDate, String message) {
        repositoryService.createDeployment()
                .addString("process.bpmn20.xml", """
                        <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL" xmlns:flowable="http://flowable.org/bpmn" targetNamespace="Examples">
                            <process id="failingProcess">
                                <startEvent id="timerStart"><timerEventDefinition>
                                    <timeCycle flowable:endDate="%s">R3/PT1H</timeCycle>
                                </timerEventDefinition></startEvent>
                                <sequenceFlow id="flow1" sourceRef="timerStart" targetRef="task"/>
                                <userTask id="task"/>
                            </process>
                        </definitions>
                        """.formatted(endDate))
                .deploy();
        String processDefinitionId = repositoryService.createProcessDefinitionQuery().singleResult().getId();
        Job timer = managementService.createTimerJobQuery().singleResult();
        managementService.moveTimerToExecutableJob(timer.getId());

        assertThatThrownBy(() -> managementService.executeJob(timer.getId()))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageStartingWith(message)
                .hasMessageContaining(processDefinitionId);
    }

    @Test
    void endDateOfTimerIsNotADate() {
        deploy("""
                <userTask id="task"/>
                <boundaryEvent id="timer" attachedToRef="task" cancelActivity="false"><timerEventDefinition>
                    <timeCycle flowable:endDate="${end}">R3/PT1H</timeCycle>
                </timerEventDefinition></boundaryEvent>
                """);
        ProcessInstance processInstance = runtimeService.createProcessInstanceBuilder()
                .processDefinitionKey("failingProcess")
                .variable("end", "2100-01-01T00:00:00")
                .start();
        runtimeService.setVariable(processInstance.getId(), "end", 5);
        Job timer = managementService.createTimerJobQuery().singleResult();
        managementService.moveTimerToExecutableJob(timer.getId());

        assertThatThrownBy(() -> managementService.executeJob(timer.getId()))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageStartingWith("Timer '")
                .hasMessageContaining("was not configured with a valid duration/time");
    }

    @Test
    void formFieldValidationIsNotBoolean() {
        assertThatThrownBy(() -> managementService.executeCommand(commandContext -> TaskHelper.isFormFieldValidationEnabled(
                VariableContainer.empty(), processEngineConfiguration, "${5}")))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageStartingWith("Unable to resolve formFieldValidationExpression to boolean value");
    }

    protected void startProcess() {
        Map<String, Object> variables = new HashMap<>();
        variables.put("blank", "");
        variables.put("value", VALUE);
        variables.put("number", 5);
        runtimeService.startProcessInstanceByKey("failingProcess", variables);
    }

    protected void deploy(String task) {
        repositoryService.createDeployment()
                .disableSchemaValidation()
                .disableBpmnValidation()
                .addString("process.bpmn20.xml", """
                        <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL" xmlns:flowable="http://flowable.org/bpmn" targetNamespace="Examples">
                            <process id="failingProcess">
                                <startEvent id="start"/>
                                <sequenceFlow id="flow1" sourceRef="start" targetRef="task"/>
                        """ + task + "</process></definitions>")
                .deploy();
    }

    public static class ArgumentDelegate implements JavaDelegate {

        public ArgumentDelegate(String argument) {
        }

        @Override
        public void execute(DelegateExecution execution) {
        }
    }

    @Test
    void helperClassNotFound() {
        assertClassNotFound(() -> new ClassDelegateHttpHandler("com.example.Missing", null).handleHttpRequest(null, null, null));
        assertClassNotFound(() -> new ClassDelegateHttpHandler("com.example.Missing", null).handleHttpResponse(null, null));
        assertClassNotFound(() -> new ClassDelegateCollectionHandler("com.example.Missing", null).resolveCollection(null, null));

        VariableAggregationDefinition aggregation = new VariableAggregationDefinition();
        aggregation.setImplementationType(ImplementationType.IMPLEMENTATION_TYPE_CLASS);
        aggregation.setImplementation("com.example.Missing");
        assertClassNotFound(() -> BpmnAggregation.resolveVariableAggregator(aggregation, null));
    }

    @Test
    void upgradeDelegateOfMigrationNotFound() {
        deploy("<userTask id='task'/>");
        startProcess();
        ProcessInstance processInstance = runtimeService.createProcessInstanceQuery().singleResult();

        assertClassNotFound(() -> processMigrationService.createProcessInstanceMigrationBuilder()
                .migrateToProcessDefinition(processInstance.getProcessDefinitionId())
                .preUpgradeJavaDelegate("com.example.Missing")
                .migrate(processInstance.getId()));
    }

    protected void assertClassNotFound(ThrowingCallable callable) {
        assertThatThrownBy(callable)
                .isExactlyInstanceOf(FlowableIllegalStateException.class)
                .hasMessage("couldn't instantiate class com.example.Missing");
    }

    @Test
    void mappedExceptionClassNotFound() {
        MapExceptionEntry entry = new MapExceptionEntry("error", "com.example.Missing", true, null);

        assertThatThrownBy(() -> ErrorPropagation.findMatchingExceptionMapping(new RuntimeException("test"), List.of(entry)))
                .isExactlyInstanceOf(FlowableIllegalStateException.class)
                .hasMessage("The class com.example.Missing of the exception mapping was not found");
    }
}
