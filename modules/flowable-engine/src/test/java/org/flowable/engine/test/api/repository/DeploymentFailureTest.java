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
package org.flowable.engine.test.api.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.xml.stream.XMLStreamException;

import org.flowable.bpmn.converter.BpmnXMLConverter;
import org.flowable.bpmn.exceptions.XMLException;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.impl.util.io.UrlStreamSource;
import org.flowable.engine.impl.test.PluggableFlowableTestCase;
import org.flowable.engine.repository.DeploymentBuilder;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.validation.ValidationError;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.sun.net.httpserver.HttpServer;

/**
 * Test for the failure information of a deployment which fails.
 */
public class DeploymentFailureTest extends PluggableFlowableTestCase {

    protected static final String DEFINITIONS_START = "<definitions xmlns='http://www.omg.org/spec/BPMN/20100524/MODEL' targetNamespace='Examples'>";

    protected boolean initialEnableSafeBpmnXml;

    @BeforeEach
    void rememberEnableSafeBpmnXml() {
        initialEnableSafeBpmnXml = processEngineConfiguration.isEnableSafeBpmnXml();
    }

    @AfterEach
    void resetEnableSafeBpmnXml() {
        processEngineConfiguration.setEnableSafeBpmnXml(initialEnableSafeBpmnXml);
    }

    @Test
    public void validationErrorsAreReturnedAsFailureDetails() {
        String resource = "org/flowable/engine/test/api/repository/DeploymentFailureTest.validationErrors.bpmn20.xml";

        // The model has to produce a warning, otherwise the check that there is no detail for it is meaningless
        BpmnModel bpmnModel = new BpmnXMLConverter().convertToBpmnModel(new UrlStreamSource(getClass().getClassLoader().getResource(resource)), false, false);
        assertThat(processEngineConfiguration.getProcessValidator().validate(bpmnModel))
                .extracting(ValidationError::getProblem, ValidationError::isWarning)
                .containsExactlyInAnyOrder(
                        tuple("flowable-servicetask-missing-implementation", false),
                        tuple("flowable-servicetask-use-local-scope-for-result-var-without-result-variable-name", true),
                        tuple("flowable-servicetask-missing-implementation", false));

        FlowableIllegalArgumentException exception = catchThrowableOfType(FlowableIllegalArgumentException.class,
                () -> repositoryService.createDeployment().addClasspathResource(resource).deploy());

        assertThat(exception).isNotNull();
        assertThat(exception.getMessage()).startsWith("Errors while parsing:\n");
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.VALIDATION_FAILED);
        assertThat(exception.getFailureDetails())
                .extracting(FlowableFailureDetail::getCode, detail -> detail.getElement().getId(), detail -> detail.getElement().getName())
                .containsExactly(
                        tuple("flowable-servicetask-missing-implementation", "firstTask", "First task"),
                        tuple("flowable-servicetask-missing-implementation", "secondTask", "Second task"));
        FlowableFailureDetail detail = exception.getFailureDetails().get(0);
        assertThat(detail.getMessage())
                .isEqualTo("One of the attributes 'class', 'delegateExpression', 'type', 'operation', or 'expression' is mandatory on serviceTask.");
        assertThat(detail.getLine()).isNull();
        assertThat(detail.getDefinition().getId()).isNull();
        assertThat(detail.getDefinition().getKey()).isEqualTo("invalidProcess");
        assertThat(detail.getDefinition().getName()).isEqualTo("Invalid process");
        assertThat(detail.getDefinition().getType()).isEqualTo("bpmn");

        assertThat(repositoryService.createDeploymentQuery().count()).isZero();
    }

    @Test
    public void expressionSyntaxErrorIsReturnedAsFailureDetail() {
        FlowableException exception = catchThrowableOfType(FlowableException.class, () -> repositoryService.createDeployment()
                .addClasspathResource("org/flowable/engine/test/api/repository/DeploymentFailureTest.expressionSyntaxError.bpmn20.xml")
                .deploy());

        assertThat(exception).isExactlyInstanceOf(FlowableIllegalStateException.class);
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.VALIDATION_FAILED);
        assertThat(exception.getFailureDetails()).singleElement().satisfies(detail -> {
            assertThat(detail.getCode()).isEqualTo(FlowableFailureCodes.DETAIL_EXPRESSION_SYNTAX);
            assertThat(detail.getMessage()).isEqualTo("Syntax error in expression '${customer.': unexpected end of the expression");
            assertThat(detail.getDefinition().getId()).isNull();
            assertThat(detail.getDefinition().getKey()).isEqualTo("syntaxErrorProcess");
            assertThat(detail.getDefinition().getName()).isEqualTo("Syntax error process");
            assertThat(detail.getDefinition().getType()).isEqualTo("bpmn");
            assertThat(detail.getElement().getId()).isEqualTo("task");
            assertThat(detail.getElement().getName()).isEqualTo("Task");
        });

        assertThat(repositoryService.createDeploymentQuery().count()).isZero();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "${customer.                        | 1 | 12 | unexpected end of the expression",
            "${price * (1 + tax}                | 1 | 19 | unexpected '}'",
            "${price > 10&#10;  ? 'high' 'low'} | 2 | 12 | unexpected 'low'",
            "${'open}                           | 1 | 3  | unterminated string"
    })
    void expressionSyntaxErrorHasTheReasonAndTheLocation(String expression, int line, int column, String reason) {
        // The surrounding whitespace is not part of the expression that is parsed
        FlowableException exception = catchThrowableOfType(FlowableException.class, () -> deploy("""
                <process id="syntaxErrorProcess" name="Syntax error process">
                    <startEvent id="start"/>
                    <sequenceFlow id="flow1" sourceRef="start" targetRef="task"/>
                    <serviceTask id="task" name="Task" flowable:expression="&#10;  %s "/>
                </process>
                """.formatted(expression)));

        assertThat(exception.getFailureDetails()).singleElement().satisfies(detail -> {
            assertThat(detail.getCode()).isEqualTo(FlowableFailureCodes.DETAIL_EXPRESSION_SYNTAX);
            assertThat(detail.getMessage()).isEqualTo("Syntax error in expression '" + expression.replace("&#10;", "\n") + "': " + reason);
            assertThat(detail.getLine()).isEqualTo(line);
            assertThat(detail.getColumn()).isEqualTo(column);
        });
    }

    @Test
    void expressionSyntaxErrorInSubProcessPointsToTheTask() {
        FlowableException exception = catchThrowableOfType(FlowableException.class, () -> deploy("""
                <process id="syntaxErrorProcess" name="Syntax error process">
                    <startEvent id="start"/>
                    <sequenceFlow id="flow1" sourceRef="start" targetRef="sub"/>
                    <subProcess id="sub" name="Sub">
                        <startEvent id="subStart"/>
                        <sequenceFlow id="flow2" sourceRef="subStart" targetRef="task"/>
                        <serviceTask id="task" name="Task" flowable:expression="${customer."/>
                    </subProcess>
                </process>
                """));

        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.VALIDATION_FAILED);
        assertThat(exception.getFailureDetails())
                .extracting(detail -> detail.getDefinition().getKey(), detail -> detail.getElement().getId())
                .containsExactly(tuple("syntaxErrorProcess", "task"));
    }

    @Test
    void invalidTimerOfStartEvent() {
        FlowableException exception = catchThrowableOfType(FlowableException.class, () -> deploy("""
                <process id="timerProcess" name="Timer process">
                    <startEvent id="start" name="Every day">
                        <timerEventDefinition><timeCycle>each day</timeCycle></timerEventDefinition>
                    </startEvent>
                </process>
                """));

        assertThat(exception).isExactlyInstanceOf(FlowableIllegalStateException.class);
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.VALIDATION_FAILED);
        assertThat(exception.getFailureDetails()).singleElement().satisfies(detail -> {
            assertThat(detail.getCode()).isEqualTo(FlowableFailureCodes.DETAIL_TIMER_INVALID);
            assertThat(detail.getMessage()).isEqualTo("The timer cycle 'each day' is not valid");
            assertThat(detail.getDefinition().getId()).isNull();
            assertThat(detail.getDefinition().getKey()).isEqualTo("timerProcess");
            assertThat(detail.getElement().getId()).isEqualTo("start");
            assertThat(detail.getElement().getName()).isEqualTo("Every day");
        });
        assertThat(repositoryService.createDeploymentQuery().count()).isZero();
    }

    protected void deploy(String process) {
        repositoryService.createDeployment()
                .addString("process.bpmn20.xml", """
                        <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL" xmlns:flowable="http://flowable.org/bpmn" targetNamespace="Examples">
                        %s
                        </definitions>
                        """.formatted(process))
                .deploy();
    }

    @Test
    void unknownPropertyInStartEventHasTheDefinition() {
        FlowableException exception = catchThrowableOfType(FlowableException.class, () -> repositoryService.createDeployment()
                .addClasspathResource("org/flowable/engine/test/api/repository/DeploymentFailureTest.unknownPropertyInStartEvent.bpmn20.xml")
                .deploy());

        assertThat(exception).isExactlyInstanceOf(FlowableIllegalStateException.class);
        assertThat(exception.getMessage()).contains("with DefinitionVariableContainer[", "definitionKey='timerProcess'");
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.EXPRESSION_FAILED);
        assertThat(exception.getFailureDetails()).singleElement().satisfies(detail -> {
            assertThat(detail.getCode()).isEqualTo(FlowableFailureCodes.DETAIL_EXPRESSION_UNKNOWN_PROPERTY);
            // The definition is not deployed, there is nothing that can be found with its id
            assertThat(detail.getDefinition().getId()).isNull();
            assertThat(detail.getDefinition().getKey()).isEqualTo("timerProcess");
            assertThat(detail.getDefinition().getName()).isEqualTo("Timer process");
            assertThat(detail.getDefinition().getType()).isEqualTo("bpmn");
        });

        assertThat(repositoryService.createDeploymentQuery().count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void schemaErrorsAreReturnedAsFailureDetails(boolean enableSafeBpmnXml) {
        processEngineConfiguration.setEnableSafeBpmnXml(enableSafeBpmnXml);

        FlowableIllegalArgumentException exception = deployInvalidXml(DEFINITIONS_START
                + "<process id='invalidProcess' name='Invalid process'>"
                + "  <startEvent id='start' name='Start'><unknownInStart><nested/></unknownInStart></startEvent>"
                // Errors about an attribute are reported when the element starts
                + "  <userTask id='review' name='Review' startQuantity='many'/>"
                // Errors about missing content are reported when the element ends
                + "  <userTask id='approve' name='Approve'><ioSpecification id='specification'><documentation>Empty</documentation></ioSpecification></userTask>"
                + "  <userTask id='archive'><ioSpecification/></userTask>"
                + "  <unknownInProcess/>"
                + "</process>"
                + "</definitions>");

        assertThat(exception.getFailureDetails())
                .extracting(FlowableFailureDetail::getCode, DeploymentFailureTest::getElementId, DeploymentFailureTest::getElementName)
                .containsExactly(
                        tuple("cvc-complex-type.2.4.a", "start", "Start"),
                        tuple("cvc-datatype-valid.1.2.1", "review", "Review"),
                        tuple("cvc-attribute.3", "review", "Review"),
                        tuple("cvc-complex-type.2.4.b", "specification", null),
                        tuple("cvc-complex-type.2.4.b", "archive", null),
                        tuple("cvc-complex-type.2.4.a", null, null));
        assertThat(exception.getFailureDetails()).allSatisfy(detail -> {
            assertThat(detail.getMessage()).doesNotContain("cvc-");
            assertThat(detail.getLine()).isNull();
            assertThat(detail.getDefinition().getId()).isNull();
            assertThat(detail.getDefinition().getKey()).isEqualTo("invalidProcess");
            assertThat(detail.getDefinition().getName()).isEqualTo("Invalid process");
            assertThat(detail.getDefinition().getType()).isEqualTo("bpmn");
        });
        assertThat(exception.getFailureDetails().get(1).getMessage()).isEqualTo("'many' is not a valid value for 'integer'.");
        // The message is the one of the first error
        assertThat(exception.getMessage())
                .startsWith("cvc-complex-type.2.4.a: Invalid content was found starting with element")
                .contains("unknownInStart")
                .isEqualTo("cvc-complex-type.2.4.a: " + exception.getFailureDetails().get(0).getMessage());
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void schemaErrorsOutsideOfAProcessHaveNoDefinition(boolean enableSafeBpmnXml) {
        processEngineConfiguration.setEnableSafeBpmnXml(enableSafeBpmnXml);

        FlowableIllegalArgumentException exception = deployInvalidXml(
                "<definitions id='definitions' name='Definitions' xmlns='http://www.omg.org/spec/BPMN/20100524/MODEL' targetNamespace='Examples'>"
                        + "<message id='message' name='Message'><unknownInMessage/></message>"
                        + "<unknownInDefinitions id='unknown' name='Unknown'/>"
                        + "<process id='validProcess'><startEvent id='start'/></process>"
                        + "</definitions>");

        assertThat(exception.getFailureDetails())
                .extracting(FlowableFailureDetail::getCode, FlowableFailureDetail::getDefinition, DeploymentFailureTest::getElementId,
                        DeploymentFailureTest::getElementName)
                .containsExactly(
                        tuple("cvc-complex-type.2.4.a", null, "message", "Message"),
                        tuple("cvc-complex-type.2.4.a", null, "unknown", "Unknown"));
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void schemaErrorDirectlyInTheRootElementHasNoLocation(boolean enableSafeBpmnXml) {
        processEngineConfiguration.setEnableSafeBpmnXml(enableSafeBpmnXml);

        FlowableIllegalArgumentException exception = deployInvalidXml(
                "<definitions id='definitions' name='Definitions' xmlns='http://www.omg.org/spec/BPMN/20100524/MODEL' targetNamespace='Examples'>"
                        + "<unknownInDefinitions/><process id='validProcess'><startEvent id='start'/></process></definitions>");

        assertThat(exception.getFailureDetails())
                .extracting(FlowableFailureDetail::getCode, FlowableFailureDetail::getDefinition, FlowableFailureDetail::getElement)
                .containsExactly(tuple("cvc-complex-type.2.4.a", null, null));
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void xmlWhichIsNotWellFormedIsReturnedAsFailureDetail(boolean enableSafeBpmnXml) {
        processEngineConfiguration.setEnableSafeBpmnXml(enableSafeBpmnXml);
        String xml = DEFINITIONS_START + "<process id='invalidProcess'><startEvent id='start'></process></definitions>";

        FlowableIllegalArgumentException exception = deployInvalidXml(xml);
        assertNotWellFormedDetail(exception.getFailureDetails());

        exception = deployInvalid(createDeployment(xml).disableSchemaValidation());
        assertNotWellFormedDetail(exception.getFailureDetails());
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void xmlWhichIsNotWellFormedAfterASchemaErrorIsTheLastFailureDetail(boolean enableSafeBpmnXml) {
        processEngineConfiguration.setEnableSafeBpmnXml(enableSafeBpmnXml);

        FlowableIllegalArgumentException exception = deployInvalidXml(DEFINITIONS_START
                + "<process id='invalidProcess'><userTask id='review' startQuantity='many'/><startEvent id='start'></process></definitions>");

        assertThat(exception.getMessage()).isEqualTo("cvc-datatype-valid.1.2.1: 'many' is not a valid value for 'integer'.");
        assertThat(exception.getFailureDetails())
                .extracting(FlowableFailureDetail::getCode)
                .containsExactly("cvc-datatype-valid.1.2.1", "cvc-attribute.3", FlowableFailureCodes.DETAIL_XML_NOT_WELL_FORMED);
        assertNotWellFormedDetail(exception.getFailureDetails().subList(2, 3));
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void numberOfSchemaErrorsIsLimited(boolean enableSafeBpmnXml) {
        processEngineConfiguration.setEnableSafeBpmnXml(enableSafeBpmnXml);
        StringBuilder tasks = new StringBuilder();
        for (int i = 0; i < 150; i++) {
            tasks.append("<userTask id='task").append(i).append("'><unknown/></userTask>");
        }

        // The XML is also not well formed after the last error
        FlowableIllegalArgumentException exception = deployInvalidXml(DEFINITIONS_START + "<process id='invalidProcess'>" + tasks + "</definitions>");

        assertThat(exception.getFailureDetails())
                .hasSize(100)
                .extracting(FlowableFailureDetail::getCode)
                .containsOnly("cvc-complex-type.2.4.a");
        assertThat(getElementId(exception.getFailureDetails().get(99))).isEqualTo("task99");
    }

    @Test
    void conversionErrorOfValidXmlIsStillAnXmlException() {
        XMLException exception = catchThrowableOfType(XMLException.class, () -> repositoryService.createDeployment()
                .addClasspathResource("org/flowable/engine/test/api/repository/DeploymentFailureTest.invalidMapException.bpmn20.xml")
                .deploy());

        assertThat(exception).isExactlyInstanceOf(XMLException.class);
        assertThat(exception).hasMessageContaining("is not valid boolean");
        assertThat(repositoryService.createDeploymentQuery().count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void elementTextWhichCanNotBeReadFromValidXmlIsStillAnXmlException(boolean validateSchema) {
        DeploymentBuilder deploymentBuilder = createDeployment(DEFINITIONS_START
                + "<process id='validProcess'><documentation>Some <b xmlns='http://www.w3.org/1999/xhtml'>bold</b> text</documentation>"
                + "<startEvent id='start'/></process></definitions>");
        if (!validateSchema) {
            deploymentBuilder.disableSchemaValidation();
        }

        XMLException exception = catchThrowableOfType(XMLException.class, deploymentBuilder::deploy);

        assertThat(exception).isExactlyInstanceOf(XMLException.class);
        assertThat(exception).hasMessage("Error processing BPMN document").hasCauseInstanceOf(XMLStreamException.class);
        assertThat(repositoryService.createDeploymentQuery().count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void externalEntitiesAreNotFetched(boolean enableSafeBpmnXml) throws Exception {
        processEngineConfiguration.setEnableSafeBpmnXml(enableSafeBpmnXml);
        List<String> requests = Collections.synchronizedList(new ArrayList<>());
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestURI().toString());
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        try {
            String url = "http://" + server.getAddress().getAddress().getHostAddress() + ":" + server.getAddress().getPort();
            String process = DEFINITIONS_START + "<process id='validProcess'><documentation>%s</documentation><startEvent id='start'/></process></definitions>";

            deployAndDelete("<!DOCTYPE definitions [<!ENTITY external SYSTEM '" + url + "/general'>]>" + process.formatted("Text &external;"));
            deployAndDelete("<!DOCTYPE definitions [<!ENTITY % external SYSTEM '" + url + "/parameter'> %external;]>" + process.formatted("Text"));
            deployAndDelete("<!DOCTYPE definitions SYSTEM '" + url + "/dtd'>" + process.formatted("Text"));
        } finally {
            server.stop(0);
        }
        assertThat(requests).isEmpty();
    }

    protected void deployAndDelete(String xml) {
        String deploymentId = createDeployment(xml).deploy().getId();
        try {
            assertThat(repositoryService.createProcessDefinitionQuery().deploymentId(deploymentId).list())
                    .extracting(ProcessDefinition::getKey)
                    .containsExactly("validProcess");
        } finally {
            repositoryService.deleteDeployment(deploymentId, true);
        }
    }

    protected DeploymentBuilder createDeployment(String xml) {
        return repositoryService.createDeployment().addString("test.bpmn20.xml", xml);
    }

    protected FlowableIllegalArgumentException deployInvalidXml(String xml) {
        return deployInvalid(createDeployment(xml));
    }

    protected FlowableIllegalArgumentException deployInvalid(DeploymentBuilder deploymentBuilder) {
        FlowableIllegalArgumentException exception = catchThrowableOfType(FlowableIllegalArgumentException.class, deploymentBuilder::deploy);
        assertThat(exception).isExactlyInstanceOf(FlowableIllegalArgumentException.class);
        assertThat(exception).hasCauseExactlyInstanceOf(XMLException.class);
        assertThat(exception.getMessage()).isEqualTo(exception.getCause().getMessage());
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.DEFINITION_MALFORMED);
        assertThat(repositoryService.createDeploymentQuery().count()).isZero();
        return exception;
    }

    protected static void assertNotWellFormedDetail(List<FlowableFailureDetail> failureDetails) {
        assertThat(failureDetails)
                .extracting(FlowableFailureDetail::getCode, FlowableFailureDetail::getMessage, FlowableFailureDetail::getLine,
                        FlowableFailureDetail::getDefinition, FlowableFailureDetail::getElement)
                .containsExactly(tuple(FlowableFailureCodes.DETAIL_XML_NOT_WELL_FORMED,
                        "The element type \"startEvent\" must be terminated by the matching end-tag \"</startEvent>\".", null, null, null));
    }

    protected static String getElementId(FlowableFailureDetail detail) {
        return detail.getElement() == null ? null : detail.getElement().getId();
    }

    protected static String getElementName(FlowableFailureDetail detail) {
        return detail.getElement() == null ? null : detail.getElement().getName();
    }
}
