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

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.flowable.engine.impl.test.PluggableFlowableTestCase;
import org.flowable.engine.repository.DeploymentBuilder;
import org.flowable.engine.repository.ProcessDefinition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.sun.net.httpserver.HttpServer;

/**
 * Tests that a deployment does not access anything outside of its XML.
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
}
