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

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.flowable.dmn.api.DmnDeploymentBuilder;
import org.flowable.dmn.engine.test.AbstractFlowableDmnTest;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.sun.net.httpserver.HttpServer;

/**
 * Tests that a deployment does not access anything outside of its XML.
 */
public class DeploymentFailureTest extends AbstractFlowableDmnTest {

    protected static final String VALID_DECISION = "<decision id='validDecision' name='Valid decision'><decisionTable id='table'><output id='output'/></decisionTable></decision>";

    protected boolean initialEnableSafeDmnXml;

    @Before
    public void rememberEnableSafeDmnXml() {
        initialEnableSafeDmnXml = dmnEngineConfiguration.isEnableSafeDmnXml();
    }

    @After
    public void resetEnableSafeDmnXml() {
        dmnEngineConfiguration.setEnableSafeDmnXml(initialEnableSafeDmnXml);
    }

    @Test
    public void externalEntitiesAreNotFetched() throws Exception {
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
}
