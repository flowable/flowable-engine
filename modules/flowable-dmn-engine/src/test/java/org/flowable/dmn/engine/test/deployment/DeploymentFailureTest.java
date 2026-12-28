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
package org.flowable.dmn.engine.test.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.dmn.api.DmnDeploymentBuilder;
import org.flowable.dmn.engine.test.BaseFlowableDmnTest;
import org.flowable.dmn.xml.exception.DmnXMLException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

/**
 * Test for the failure information of a deployment which fails.
 */
class DeploymentFailureTest extends BaseFlowableDmnTest {

    protected static final String DEFINITIONS_START = "<definitions xmlns='https://www.omg.org/spec/DMN/20191111/MODEL/' id='definitions' name='Definitions' namespace='Examples'>";

    protected static final String VALID_DECISION = "<decision id='validDecision' name='Valid decision'><decisionTable id='table'><output id='output'/></decisionTable></decision>";

    protected boolean initialEnableSafeDmnXml;

    @BeforeEach
    void rememberEnableSafeDmnXml() {
        initialEnableSafeDmnXml = dmnEngineConfiguration.isEnableSafeDmnXml();
    }

    @AfterEach
    void resetEnableSafeDmnXml() {
        dmnEngineConfiguration.setEnableSafeDmnXml(initialEnableSafeDmnXml);
    }

    @Test
    void schemaErrorsAreReturnedAsFailureDetails() {
        dmnEngineConfiguration.setEnableSafeDmnXml(false);
        assertSchemaErrorsAreReturnedAsFailureDetails();
    }

    @Test
    void schemaErrorsAreReturnedAsFailureDetailsWithSafeXml() {
        dmnEngineConfiguration.setEnableSafeDmnXml(true);
        assertSchemaErrorsAreReturnedAsFailureDetails();
    }

    protected void assertSchemaErrorsAreReturnedAsFailureDetails() {
        FlowableIllegalArgumentException exception = deployInvalid(createDeployment(DEFINITIONS_START
                + "<decision id='firstDecision' name='First decision'>"
                // Errors about an attribute are reported when the element starts
                + "  <decisionTable id='table' hitPolicy='NONE'>"
                // Errors about missing content are reported when the element ends
                + "    <input id='input' label='Input'><description>Empty</description></input>"
                + "    <output id='output' name='Output'/>"
                + "  </decisionTable>"
                + "  <unknownInDecision/>"
                + "</decision>"
                + "<decision id='secondDecision' name='Second decision'><decisionTable/></decision>"
                + "</definitions>"));

        assertThat(exception.getFailureDetails())
                .extracting(
                        FlowableFailureDetail::getCode,
                        detail -> detail.getDefinition().getKey(),
                        detail -> detail.getDefinition().getName(),
                        detail -> detail.getElement() == null ? null : detail.getElement().getId())
                .containsExactly(
                        tuple("cvc-enumeration-valid", "firstDecision", "First decision", "table"),
                        tuple("cvc-attribute.3", "firstDecision", "First decision", "table"),
                        tuple("cvc-complex-type.2.4.b", "firstDecision", "First decision", "input"),
                        tuple("cvc-complex-type.2.4.d", "firstDecision", "First decision", null),
                        tuple("cvc-complex-type.2.4.b", "secondDecision", "Second decision", null));
        assertThat(exception.getFailureDetails()).allSatisfy(detail -> {
            assertThat(detail.getMessage()).doesNotContain("cvc-");
            assertThat(detail.getLine()).isNull();
            assertThat(detail.getDefinition().getId()).isNull();
            assertThat(detail.getDefinition().getType()).isEqualTo("dmn");
        });
        assertThat(exception.getMessage())
                .startsWith("cvc-enumeration-valid: Value 'NONE' is not facet-valid")
                .isEqualTo("cvc-enumeration-valid: " + exception.getFailureDetails().get(0).getMessage());
    }

    @Test
    void xmlWhichIsNotWellFormedIsReturnedAsFailureDetail() {
        String xml = DEFINITIONS_START + "<decision id='invalidDecision' name='Invalid decision'><decisionTable id='table'></decision></definitions>";

        dmnEngineConfiguration.setEnableSafeDmnXml(false);
        assertNotWellFormedDetail(deployInvalid(createDeployment(xml)));

        dmnEngineConfiguration.setEnableSafeDmnXml(true);
        assertNotWellFormedDetail(deployInvalid(createDeployment(xml)));
        assertNotWellFormedDetail(deployInvalid(createDeployment(xml).disableSchemaValidation()));
    }

    @Test
    void contentWhichIsNotXmlIsReturnedAsFailureDetail() {
        // The namespace is read before the validation, and that fails already
        for (boolean enableSafeDmnXml : new boolean[] { true, false }) {
            dmnEngineConfiguration.setEnableSafeDmnXml(enableSafeDmnXml);
            FlowableIllegalArgumentException exception = deployInvalid(createDeployment("no xml"));
            assertThat(exception.getFailureDetails())
                    .extracting(FlowableFailureDetail::getCode, FlowableFailureDetail::getMessage)
                    .containsExactly(tuple(FlowableFailureCodes.DETAIL_XML_NOT_WELL_FORMED, "Content is not allowed in prolog."));
        }
    }

    @Test
    void elementTextWhichCanNotBeReadFromWellFormedXmlIsStillADmnXmlException() {
        assertThatThrownBy(() -> createDeployment(DEFINITIONS_START + "<description>Some <b>bold</b> text</description>" + VALID_DECISION + "</definitions>")
                .disableSchemaValidation()
                .deploy())
                .isExactlyInstanceOf(DmnXMLException.class)
                .hasMessage("Error processing DMN document");
        assertThat(repositoryService.createDeploymentQuery().count()).isZero();
    }

    @Test
    void externalEntitiesAreNotFetched() throws Exception {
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
            // The schema of DMN 1.1 is used when there is a DOCTYPE
            String definitions = "<definitions xmlns='http://www.omg.org/spec/DMN/20151101' id='definitions' name='Definitions' namespace='Examples'>"
                    + "<description>%s</description>" + VALID_DECISION + "</definitions>";

            dmnEngineConfiguration.setEnableSafeDmnXml(false);
            deployAndDelete("<!DOCTYPE definitions [<!ENTITY external SYSTEM '" + url + "/general'>]>" + definitions.formatted("Text &external;"));
            deployAndDelete("<!DOCTYPE definitions [<!ENTITY % external SYSTEM '" + url + "/parameter'> %external;]>" + definitions.formatted("Text"));
            deployAndDelete("<!DOCTYPE definitions SYSTEM '" + url + "/dtd'>" + definitions.formatted("Text"));
        } finally {
            server.stop(0);
        }
        assertThat(requests).isEmpty();
    }

    protected void deployAndDelete(String xml) {
        String deploymentId = createDeployment(xml).deploy().getId();
        try {
            assertThat(repositoryService.createDecisionQuery().deploymentId(deploymentId).singleResult().getKey()).isEqualTo("validDecision");
        } finally {
            repositoryService.deleteDeployment(deploymentId);
        }
    }

    protected DmnDeploymentBuilder createDeployment(String xml) {
        return repositoryService.createDeployment().addString("test.dmn", xml);
    }

    protected FlowableIllegalArgumentException deployInvalid(DmnDeploymentBuilder deploymentBuilder) {
        FlowableIllegalArgumentException exception = catchThrowableOfType(FlowableIllegalArgumentException.class, deploymentBuilder::deploy);
        assertThat(exception).isExactlyInstanceOf(FlowableIllegalArgumentException.class);
        assertThat(exception).hasCauseExactlyInstanceOf(DmnXMLException.class);
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.DEFINITION_MALFORMED);
        assertThat(repositoryService.createDeploymentQuery().count()).isZero();
        return exception;
    }

    protected static void assertNotWellFormedDetail(FlowableIllegalArgumentException exception) {
        assertThat(exception.getFailureDetails())
                .extracting(FlowableFailureDetail::getCode, FlowableFailureDetail::getMessage, FlowableFailureDetail::getLine,
                        FlowableFailureDetail::getDefinition, FlowableFailureDetail::getElement)
                .containsExactly(tuple(FlowableFailureCodes.DETAIL_XML_NOT_WELL_FORMED,
                        "The element type \"decisionTable\" must be terminated by the matching end-tag \"</decisionTable>\".", null, null, null));
    }
}
