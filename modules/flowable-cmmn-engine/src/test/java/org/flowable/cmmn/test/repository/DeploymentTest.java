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
package org.flowable.cmmn.test.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;

import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.flowable.cmmn.api.repository.CaseDefinition;
import org.flowable.cmmn.api.repository.CmmnDeploymentBuilder;
import org.flowable.cmmn.converter.CmmnXMLException;
import org.flowable.cmmn.converter.CmmnXmlConverter;
import org.flowable.cmmn.engine.impl.persistence.entity.deploy.CaseDefinitionCacheEntry;
import org.flowable.cmmn.engine.test.CmmnDeployment;
import org.flowable.cmmn.model.CmmnModel;
import org.flowable.cmmn.model.PlanItem;
import org.flowable.cmmn.test.FlowableCmmnTestCase;
import org.flowable.cmmn.validation.CaseValidator;
import org.flowable.cmmn.validation.CaseValidatorImpl;
import org.flowable.cmmn.validation.validator.ValidationEntry;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.impl.persistence.deploy.DefaultDeploymentCache;
import org.flowable.common.engine.impl.persistence.deploy.DeploymentCache;
import org.flowable.common.engine.impl.util.io.UrlStreamSource;
import org.h2.util.IOUtils;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

/**
 * @author Joram Barrez
 * @author Filip Hrisafov
 */
public class DeploymentTest extends FlowableCmmnTestCase {

    /**
     * Simplest test possible: deploy the simple-case.cmmn (from the cmmn-converter module) and see if 
     * - a deployment exists
     * - a resource exists
     * - a case definition was created 
     * - that case definition is in the cache
     * - case definition properties set
     */
    @Test
    public void testCaseDefinitionDeployed() throws Exception {

        DeploymentCache<CaseDefinitionCacheEntry> caseDefinitionCache = cmmnEngineConfiguration.getCaseDefinitionCache();
        caseDefinitionCache.clear();

        String deploymentId = cmmnRepositoryService.createDeployment()
            .addClasspathResource("org/flowable/cmmn/test/repository/DeploymentTest.testCaseDefinitionDeployed.cmmn").deploy().getId();

        org.flowable.cmmn.api.repository.CmmnDeployment cmmnDeployment = cmmnRepositoryService.createDeploymentQuery().singleResult();
        assertThat(cmmnDeployment).isNotNull();
        
        List<String> resourceNames = cmmnRepositoryService.getDeploymentResourceNames(cmmnDeployment.getId());
        assertThat(resourceNames).hasSize(1);
        assertThat(resourceNames.get(0)).isEqualTo("org/flowable/cmmn/test/repository/DeploymentTest.testCaseDefinitionDeployed.cmmn");
        
        InputStream inputStream = cmmnRepositoryService.getResourceAsStream(cmmnDeployment.getId(), resourceNames.get(0));
        assertThat(inputStream).isNotNull();
        inputStream.close();
        
        assertThat(((DefaultDeploymentCache<CaseDefinitionCacheEntry>) caseDefinitionCache).getAll()).hasSize(1);

        CaseDefinitionCacheEntry cachedCaseDefinition = ((DefaultDeploymentCache<CaseDefinitionCacheEntry>) caseDefinitionCache).getAll().iterator().next();
        assertThat(cachedCaseDefinition)
                .extracting(
                        CaseDefinitionCacheEntry::getCase,
                        CaseDefinitionCacheEntry::getCmmnModel,
                        CaseDefinitionCacheEntry::getCaseDefinition)
                .isNotNull();
        
        CaseDefinition caseDefinition = cachedCaseDefinition.getCaseDefinition();
        assertThat(caseDefinition)
                .extracting(
                        CaseDefinition::getId,
                        CaseDefinition::getDeploymentId,
                        CaseDefinition::getKey,
                        CaseDefinition::getResourceName)
                .isNotNull();
        assertThat(caseDefinition.getVersion()).isPositive();
        
        caseDefinition = cmmnRepositoryService.createCaseDefinitionQuery().deploymentId(cmmnDeployment.getId()).singleResult();
        assertThat(caseDefinition)
                .extracting(
                        CaseDefinition::getId,
                        CaseDefinition::getDeploymentId,
                        CaseDefinition::getKey,
                        CaseDefinition::getResourceName)
                .isNotNull();
        assertThat(caseDefinition.getVersion()).isEqualTo(1);
        
        CmmnModel cmmnModel = cmmnRepositoryService.getCmmnModel(caseDefinition.getId());
        assertThat(cmmnModel).isNotNull();
        
        // CmmnParser should have added behavior to plan items
        assertThat(cmmnModel.getPrimaryCase().getPlanModel().getPlanItems())
                .extracting(PlanItem::getBehavior)
                .isNotNull();

        cmmnRepositoryService.deleteDeployment(deploymentId, true);
    }
    
    @Test
    @CmmnDeployment
    public void testCaseDefinitionDI() throws Exception {
        org.flowable.cmmn.api.repository.CmmnDeployment cmmnDeployment = cmmnRepositoryService.createDeploymentQuery().singleResult();
        assertThat(cmmnDeployment).isNotNull();
        
        List<String> resourceNames = cmmnRepositoryService.getDeploymentResourceNames(cmmnDeployment.getId());
        assertThat(resourceNames).hasSize(2);
        
        String resourceName = "org/flowable/cmmn/test/repository/DeploymentTest.testCaseDefinitionDI.cmmn";
        String diagramResourceName = "org/flowable/cmmn/test/repository/DeploymentTest.testCaseDefinitionDI.caseB.png";
        assertThat(resourceNames).contains(resourceName, diagramResourceName);
        
        InputStream inputStream = cmmnRepositoryService.getResourceAsStream(cmmnDeployment.getId(), resourceName);
        assertThat(inputStream).isNotNull();
        IOUtils.closeSilently(inputStream);
        
        InputStream diagramInputStream = cmmnRepositoryService.getResourceAsStream(cmmnDeployment.getId(), diagramResourceName);
        assertThat(diagramInputStream).isNotNull();
        IOUtils.closeSilently(diagramInputStream);
        
        CaseDefinition caseDefinition = cmmnRepositoryService.createCaseDefinitionQuery().deploymentId(cmmnDeployment.getId()).singleResult();
        
        InputStream caseDiagramInputStream = cmmnRepositoryService.getCaseDiagram(caseDefinition.getId());
        assertThat(caseDiagramInputStream).isNotNull();
        IOUtils.closeSilently(caseDiagramInputStream);
    }

    @Test
    public void testBulkInsertCmmnDeployments() {

        List<String> deploymentIds = cmmnEngineConfiguration.getCommandExecutor()
            .execute(commandContext -> {
                org.flowable.cmmn.api.repository.CmmnDeployment deployment1 = cmmnRepositoryService.createDeployment()
                    .name("First deployment")
                    .key("one-human")
                    .category("test")
                    .addClasspathResource("org/flowable/cmmn/test/one-human-task-model.cmmn")
                    .deploy();
                org.flowable.cmmn.api.repository.CmmnDeployment deployment2 = cmmnRepositoryService.createDeployment()
                    .name("Second deployment")
                    .key("example-task")
                    .addClasspathResource("org/flowable/cmmn/test/example-task-model.cmmn")
                    .deploy();

                return Arrays.asList(deployment1.getId(), deployment2.getId());
            });

        assertThat(cmmnRepositoryService.getDeploymentResourceNames(deploymentIds.get(0)))
            .containsExactlyInAnyOrder("org/flowable/cmmn/test/one-human-task-model.cmmn");

        assertThat(cmmnRepositoryService.getDeploymentResourceNames(deploymentIds.get(1)))
            .containsExactlyInAnyOrder("org/flowable/cmmn/test/example-task-model.cmmn");

        assertThat(cmmnRepositoryService.createDeploymentQuery().list())
            .as("Deployment time not null")
            .allSatisfy(deployment -> assertThat(deployment.getDeploymentTime()).as(deployment.getName()).isNotNull())
            .extracting(org.flowable.cmmn.api.repository.CmmnDeployment::getId, org.flowable.cmmn.api.repository.CmmnDeployment::getName,
                org.flowable.cmmn.api.repository.CmmnDeployment::getKey, org.flowable.cmmn.api.repository.CmmnDeployment::getCategory)
            .as("id, name, key, category")
            .containsExactlyInAnyOrder(
                tuple(deploymentIds.get(0), "First deployment", "one-human", "test"),
                tuple(deploymentIds.get(1), "Second deployment", "example-task", null)
            );

        deploymentIds.forEach(deploymentId -> cmmnRepositoryService.deleteDeployment(deploymentId, true));
    }

    @Test
    public void deployingCaseModelWithErrorsShouldFail() {
        assertThatThrownBy(() -> cmmnRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/repository/DeploymentTest.testCaseDefinitionWithErrors.cmmn")
                .deploy())
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessageContaining("Errors while parsing:\n")
                .hasMessageContaining("| Problem: 'flowable-humantask-listener-event-missing'] : Element 'event' is mandatory on taskListener "
                        + "- [Extra info : caseDefinitionId = myCase | caseDefinitionName = My Invalid Case Model |  | id = task1 |  | name = Task 1 | ] ( line: 12, column: 54)\n")
                .hasMessageContaining("| Problem: 'flowable-humantask-listener-implementation-missing'] : Element 'class', 'expression' or 'delegateExpression' or type=\"script\" is mandatory on taskListener "
                        + "- [Extra info : caseDefinitionId = myCase | caseDefinitionName = My Invalid Case Model |  | id = task1 |  | name = Task 1 | ] ( line: 12, column: 54)\n")
        ;

        assertThat(cmmnRepositoryService.createCaseDefinitionQuery().list()).isEmpty();
    }

    @Test
    public void validationErrorsAreReturnedAsFailureDetails() {
        String resource = "org/flowable/cmmn/test/repository/DeploymentTest.testCaseDefinitionWithErrorsAndWarning.cmmn";

        // The model has to produce a warning, otherwise the check that there is no detail for it is meaningless
        CmmnModel cmmnModel = new CmmnXmlConverter()
                .convertToCmmnModel(new UrlStreamSource(getClass().getClassLoader().getResource(resource)), false, false);
        assertThat(cmmnEngineConfiguration.getCaseValidator().validate(cmmnModel))
                .extracting(ValidationEntry::getProblem, ValidationEntry::getLevel)
                .containsExactlyInAnyOrder(
                        tuple("flowable-humantask-listener-event-missing", ValidationEntry.Level.Error),
                        tuple("flowable-humantask-listener-implementation-missing", ValidationEntry.Level.Error),
                        tuple("flowable-plan-model-empty", ValidationEntry.Level.Warning));

        FlowableIllegalArgumentException exception = catchThrowableOfType(FlowableIllegalArgumentException.class,
                () -> cmmnRepositoryService.createDeployment().addClasspathResource(resource).deploy());

        assertThat(exception).isNotNull();
        assertThat(exception.getMessage()).startsWith("Errors while parsing:\n");
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.VALIDATION_FAILED);
        assertThat(exception.getFailureDetails())
                .extracting(FlowableFailureDetail::getCode, detail -> detail.getElement().getId(), detail -> detail.getElement().getName())
                .containsExactly(
                        tuple("flowable-humantask-listener-event-missing", "task1", "Task 1"),
                        tuple("flowable-humantask-listener-implementation-missing", "task1", "Task 1"));
        FlowableFailureDetail detail = exception.getFailureDetails().get(0);
        assertThat(detail.getMessage()).isEqualTo("Element 'event' is mandatory on taskListener");
        assertThat(detail.getLine()).isNull();
        assertThat(detail.getDefinition().getId()).isNull();
        assertThat(detail.getDefinition().getKey()).isEqualTo("myCase");
        assertThat(detail.getDefinition().getName()).isEqualTo("My Invalid Case Model");
        assertThat(detail.getDefinition().getType()).isEqualTo("cmmn");

        assertThat(cmmnRepositoryService.createDeploymentQuery().count()).isZero();
    }

    @Test
    public void alreadyDeployedCaseModelWithErrorsShouldNotFail() {
        CaseValidator originalValidator = cmmnEngineConfiguration.getCaseValidator();

        try {
            // We disable all the validations so we can test this
            cmmnEngineConfiguration.setCaseValidator(new CaseValidatorImpl());

            org.flowable.cmmn.api.repository.CmmnDeployment cmmnDeployment = cmmnRepositoryService.createDeployment()
                    .addClasspathResource("org/flowable/cmmn/test/repository/DeploymentTest.testCaseDefinitionWithErrors.cmmn")
                    .deploy();
            autoCleanupDeploymentIds.add(cmmnDeployment.getId());
            CaseDefinition caseDefinition = cmmnRepositoryService.createCaseDefinitionQuery()
                    .caseDefinitionKey("myCase")
                    .singleResult();
            assertThat(caseDefinition).isNotNull();

            cmmnEngineConfiguration.setCaseValidator(originalValidator);

            // remove it from the cache to force parsing it again
            cmmnEngineConfiguration.getDeploymentManager()
                    .getCaseDefinitionCache()
                    .clear();

            CmmnModel cmmnModel = cmmnRepositoryService.getCmmnModel(caseDefinition.getId());

            assertThat(cmmnModel).isNotNull();

        } finally {
            cmmnEngineConfiguration.setCaseValidator(originalValidator);
        }
    }

    @Test
    public void deployingCaseModelWithWarningsShouldNotFail() {
        org.flowable.cmmn.api.repository.CmmnDeployment deployment = null;

        try {
            deployment = cmmnRepositoryService.createDeployment()
                    .addClasspathResource("org/flowable/cmmn/test/repository/DeploymentTest.testCaseDefinitionWithNoPlanItems.cmmn")
                    .deploy();
            assertThat(cmmnRepositoryService.createCaseDefinitionQuery().list())
                    .extracting(CaseDefinition::getKey)
                    .containsExactlyInAnyOrder("emptyCase");
        } finally {
            if (deployment != null) {
                cmmnRepositoryService.deleteDeployment(deployment.getId(), true);
            }
        }

    }

    @Test
    public void deployingCaseModelWithEmptyCDATAShouldNotFail() {
        org.flowable.cmmn.api.repository.CmmnDeployment cmmnDeployment = cmmnRepositoryService.createDeployment()
                .addClasspathResource("org/flowable/cmmn/test/repository/DeploymentTest.testCaseDefinitionWithEmptyCDATA.cmmn")
                .deploy();
        autoCleanupDeploymentIds.add(cmmnDeployment.getId());
        CaseDefinition caseDefinition = cmmnRepositoryService.createCaseDefinitionQuery()
                .caseDefinitionKey("myCase")
                .singleResult();
        assertThat(caseDefinition).isNotNull();

    }

    @Test
    public void testCaseDefinitionDescriptionIsTruncatedToMaximumLength() {
        String documentation = "a".repeat(2500) + "b".repeat(2500);
        org.flowable.cmmn.api.repository.CmmnDeployment cmmnDeployment = cmmnRepositoryService.createDeployment()
                .addString("caseWithLongDescription.cmmn",
                        "<definitions xmlns=\"http://www.omg.org/spec/CMMN/20151109/MODEL\" targetNamespace=\"http://flowable.org/cmmn\">"
                                + "<case id=\"caseWithLongDescription\">"
                                + "<documentation>" + documentation + "</documentation>"
                                + "<casePlanModel id=\"myPlanModel\" />"
                                + "</case>"
                                + "</definitions>")
                .deploy();
        autoCleanupDeploymentIds.add(cmmnDeployment.getId());

        CaseDefinition caseDefinition = cmmnRepositoryService.createCaseDefinitionQuery()
                .caseDefinitionKey("caseWithLongDescription")
                .singleResult();
        assertThat(caseDefinition.getDescription()).isEqualTo(documentation.substring(0, 4000));
    }

    @Test
    public void schemaErrorsAreReturnedAsFailureDetails() {
        assertSchemaErrorsAreReturnedAsFailureDetails(false);
    }

    @Test
    public void schemaErrorsAreReturnedAsFailureDetailsWithSafeXml() {
        assertSchemaErrorsAreReturnedAsFailureDetails(true);
    }

    protected void assertSchemaErrorsAreReturnedAsFailureDetails(boolean enableSafeCmmnXml) {
        FlowableIllegalArgumentException exception = deployInvalidXml(enableSafeCmmnXml, true,
                "<definitions xmlns='http://www.omg.org/spec/CMMN/20151109/MODEL' xmlns:cmmndi='http://www.omg.org/spec/CMMN/20151109/CMMNDI'"
                        + " targetNamespace='Examples'>"
                        + "<case id='invalidCase' name='Invalid case'>"
                        + "  <casePlanModel id='planModel' name='Plan model'>"
                        + "    <planItem id='planItem' definitionRef='review'/>"
                        + "    <sentry id='sentry' name='Sentry'><ifPart><unknownInIfPart/></ifPart></sentry>"
                        // Errors about an attribute are reported when the element starts
                        + "    <humanTask id='review' name='Review' isBlocking='maybe'/>"
                        + "  </casePlanModel>"
                        + "  <unknownInCase/>"
                        + "</case>"
                        // Errors about missing content are reported when the element ends
                        + "<cmmndi:CMMNDI><cmmndi:CMMNDiagram id='diagram'>"
                        + "  <cmmndi:CMMNShape id='shape' cmmnElementRef='planItem'></cmmndi:CMMNShape>"
                        + "</cmmndi:CMMNDiagram></cmmndi:CMMNDI>"
                        + "</definitions>");

        assertThat(exception.getFailureDetails())
                .extracting(
                        FlowableFailureDetail::getCode,
                        detail -> detail.getDefinition() == null ? null : detail.getDefinition().getKey(),
                        detail -> detail.getElement() == null ? null : detail.getElement().getId(),
                        detail -> detail.getElement() == null ? null : detail.getElement().getName())
                .containsExactly(
                        tuple("cvc-complex-type.2.4.a", "invalidCase", "sentry", "Sentry"),
                        tuple("cvc-datatype-valid.1.2.1", "invalidCase", "review", "Review"),
                        tuple("cvc-attribute.3", "invalidCase", "review", "Review"),
                        tuple("cvc-complex-type.2.4.a", "invalidCase", null, null),
                        tuple("cvc-complex-type.2.4.b", null, "shape", null));
        assertThat(exception.getFailureDetails()).allSatisfy(detail -> {
            assertThat(detail.getMessage()).doesNotContain("cvc-");
            assertThat(detail.getLine()).isNull();
        });
        FlowableFailureDetail detail = exception.getFailureDetails().get(0);
        assertThat(detail.getDefinition().getId()).isNull();
        assertThat(detail.getDefinition().getName()).isEqualTo("Invalid case");
        assertThat(detail.getDefinition().getType()).isEqualTo("cmmn");
        assertThat(exception.getMessage())
                .startsWith("cvc-complex-type.2.4.a: Invalid content was found starting with element")
                .contains("unknownInIfPart")
                .isEqualTo("cvc-complex-type.2.4.a: " + detail.getMessage());
    }

    @Test
    public void xmlWhichIsNotWellFormedIsReturnedAsFailureDetail() {
        String xml = "<definitions xmlns='http://www.omg.org/spec/CMMN/20151109/MODEL' targetNamespace='Examples'>"
                + "<case id='invalidCase'><casePlanModel id='planModel'></case></definitions>";

        assertNotWellFormedDetail(deployInvalidXml(false, true, xml));
        assertNotWellFormedDetail(deployInvalidXml(true, true, xml));
        assertNotWellFormedDetail(deployInvalidXml(true, false, xml));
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
        boolean initialEnableSafeCmmnXml = cmmnEngineConfiguration.isEnableSafeCmmnXml();
        try {
            String url = "http://" + server.getAddress().getAddress().getHostAddress() + ":" + server.getAddress().getPort();
            String definitions = "<definitions xmlns='http://www.omg.org/spec/CMMN/20151109/MODEL' targetNamespace='Examples'>"
                    + "<case id='validCase'><documentation>%s</documentation><casePlanModel id='planModel'/></case></definitions>";

            for (boolean enableSafeCmmnXml : new boolean[] { true, false }) {
                cmmnEngineConfiguration.setEnableSafeCmmnXml(enableSafeCmmnXml);
                deployAndDelete("<!DOCTYPE definitions [<!ENTITY external SYSTEM '" + url + "/general'>]>" + definitions.formatted("Text &external;"));
                deployAndDelete("<!DOCTYPE definitions [<!ENTITY % external SYSTEM '" + url + "/parameter'> %external;]>" + definitions.formatted("Text"));
                deployAndDelete("<!DOCTYPE definitions SYSTEM '" + url + "/dtd'>" + definitions.formatted("Text"));
            }
        } finally {
            cmmnEngineConfiguration.setEnableSafeCmmnXml(initialEnableSafeCmmnXml);
            server.stop(0);
        }
        assertThat(requests).isEmpty();
    }

    protected void deployAndDelete(String xml) {
        String deploymentId = cmmnRepositoryService.createDeployment().addString("case.cmmn", xml).deploy().getId();
        try {
            assertThat(cmmnRepositoryService.createCaseDefinitionQuery().deploymentId(deploymentId).singleResult().getKey()).isEqualTo("validCase");
        } finally {
            cmmnRepositoryService.deleteDeployment(deploymentId, true);
        }
    }

    @Test
    public void elementTextWhichCanNotBeReadFromValidXmlIsStillACmmnXmlException() {
        assertThatThrownBy(() -> cmmnRepositoryService.createDeployment()
                .addString("case.cmmn", "<definitions xmlns='http://www.omg.org/spec/CMMN/20151109/MODEL' targetNamespace='Examples'>"
                        + "<case id='validCase'><documentation>Some <b xmlns='http://www.w3.org/1999/xhtml'>bold</b> text</documentation>"
                        + "<casePlanModel id='planModel'/></case></definitions>")
                .deploy())
                .isExactlyInstanceOf(CmmnXMLException.class)
                .hasMessage("Error reading documentation element");
        assertThat(cmmnRepositoryService.createDeploymentQuery().count()).isZero();
    }

    protected FlowableIllegalArgumentException deployInvalidXml(boolean enableSafeCmmnXml, boolean validateSchema, String xml) {
        boolean initialEnableSafeCmmnXml = cmmnEngineConfiguration.isEnableSafeCmmnXml();
        cmmnEngineConfiguration.setEnableSafeCmmnXml(enableSafeCmmnXml);
        try {
            CmmnDeploymentBuilder deploymentBuilder = cmmnRepositoryService.createDeployment().addString("case.cmmn", xml);
            if (!validateSchema) {
                deploymentBuilder.disableSchemaValidation();
            }
            FlowableIllegalArgumentException exception = catchThrowableOfType(FlowableIllegalArgumentException.class, deploymentBuilder::deploy);
            assertThat(exception).isExactlyInstanceOf(FlowableIllegalArgumentException.class);
            assertThat(exception).hasCauseExactlyInstanceOf(CmmnXMLException.class);
            assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.DEFINITION_MALFORMED);
            assertThat(cmmnRepositoryService.createDeploymentQuery().count()).isZero();
            return exception;
        } finally {
            cmmnEngineConfiguration.setEnableSafeCmmnXml(initialEnableSafeCmmnXml);
        }
    }

    protected static void assertNotWellFormedDetail(FlowableIllegalArgumentException exception) {
        assertThat(exception.getFailureDetails())
                .extracting(FlowableFailureDetail::getCode, FlowableFailureDetail::getMessage, FlowableFailureDetail::getLine,
                        FlowableFailureDetail::getDefinition, FlowableFailureDetail::getElement)
                .containsExactly(tuple(FlowableFailureCodes.DETAIL_XML_NOT_WELL_FORMED,
                        "The element type \"casePlanModel\" must be terminated by the matching end-tag \"</casePlanModel>\".", null, null, null));
    }

    @Test
    public void testInvalidDeploymentResources() {
        assertThatThrownBy(() -> cmmnRepositoryService.createDeployment().addInputStream("test.cmmn", null))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("inputStream for resource 'test.cmmn' is null");
        assertThatThrownBy(() -> cmmnRepositoryService.createDeployment().addClasspathResource("unknown.cmmn"))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("resource 'unknown.cmmn' not found");
        assertThatThrownBy(() -> cmmnRepositoryService.createDeployment().addString("test.cmmn", null))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("text is null");
        assertThatThrownBy(() -> cmmnRepositoryService.createDeployment().addBytes("test.cmmn", null))
                .isExactlyInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("bytes array is null");
    }

    @Test
    public void testDuplicateCaseDefinitionKey() {
        String definition = """
                <definitions xmlns="http://www.omg.org/spec/CMMN/20151109/MODEL" targetNamespace="Examples">
                    <case id="duplicate" name="Duplicate"><casePlanModel id="planModel"/></case>
                </definitions>
                """;
        FlowableIllegalArgumentException exception = catchThrowableOfType(FlowableIllegalArgumentException.class, () -> cmmnRepositoryService.createDeployment()
                .addString("one.cmmn", definition)
                .addString("two.cmmn", definition)
                .deploy());

        String message = "The deployment contains case definitions with the same key 'duplicate' (case id attribute), this is not allowed";
        assertThat(exception).hasMessage(message);
        assertThat(exception.getFailureCode()).isEqualTo(FlowableFailureCodes.VALIDATION_FAILED);
        assertThat(exception.getFailureDetails()).hasSize(1);
        FlowableFailureDetail detail = exception.getFailureDetails().get(0);
        assertThat(detail.getCode()).isEqualTo(FlowableFailureCodes.DETAIL_DUPLICATE_DEFINITION_KEY);
        assertThat(detail.getMessage()).isEqualTo(message);
        assertThat(detail.getDefinition().getId()).isNull();
        assertThat(detail.getDefinition().getKey()).isEqualTo("duplicate");
        assertThat(detail.getDefinition().getName()).isEqualTo("Duplicate");
        assertThat(detail.getDefinition().getType()).isEqualTo("cmmn");
    }

    @Test
    public void testOrStatementThatIsNotUsedCorrectly() {
        assertThatThrownBy(() -> cmmnRuntimeService.createCaseInstanceQuery().or().or())
                .isExactlyInstanceOf(FlowableIllegalStateException.class);
        assertThatThrownBy(() -> cmmnRuntimeService.createCaseInstanceQuery().endOr())
                .isExactlyInstanceOf(FlowableIllegalStateException.class);
        assertThatThrownBy(() -> cmmnHistoryService.createHistoricCaseInstanceQuery().or().or())
                .isExactlyInstanceOf(FlowableIllegalStateException.class);
        assertThatThrownBy(() -> cmmnHistoryService.createHistoricCaseInstanceQuery().endOr())
                .isExactlyInstanceOf(FlowableIllegalStateException.class);
    }
}
