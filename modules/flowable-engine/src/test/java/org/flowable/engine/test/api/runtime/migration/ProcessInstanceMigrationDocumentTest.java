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

package org.flowable.engine.test.api.runtime.migration;

import tools.jackson.core.JacksonException;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.impl.util.IoUtil;
import org.flowable.engine.impl.migration.ProcessInstanceMigrationBuilderImpl;
import org.flowable.engine.impl.migration.ProcessInstanceMigrationDocumentImpl;
import org.flowable.engine.impl.test.AbstractTestCase;
import org.flowable.engine.migration.ActivityMigrationMapping;
import org.flowable.engine.migration.ActivityMigrationMappingOptions.SingleToActivityOptions;
import org.flowable.engine.migration.ProcessInstanceMigrationDocument;
import org.flowable.engine.migration.Script;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public class ProcessInstanceMigrationDocumentTest extends AbstractTestCase {

    @Test
    public void testDeSerializeCompleteProcessInstanceMigrationDocument() {

        String definitionId = "someProcessId";
        String definitionKey = "MyProcessKey";
        Integer definitionVer = 9;
        String definitionTenantId = "admin";

        ActivityMigrationMapping oneToOneMapping = ActivityMigrationMapping.createMappingFor("originalActivity1", "newActivity1")
                .withLocalVariable("varForNewActivity1", "varValue")
                .withNewName("New name")
                .withNewDueDate("2040-10-02")
                .withNewPriority("50")
                .withNewCategory("New category")
                .withNewFormKey("NewFormKey")
                .withNewAssignee("kermit")
                .withNewOwner("fozzie")
                .withNewCandidateUsers(Arrays.asList("kermit", "fozzie"))
                .withNewCandidateGroups(Arrays.asList("users", "admins"));

        ActivityMigrationMapping manyToOneMapping = ActivityMigrationMapping
                .createMappingFor(Arrays.asList("originalActivity3", "originalActivity4"), "newActivity3")
                .withLocalVariable("varForNewActivity3", 9876)
                .withNewPriority("99")
                .withNewFormKey("UpdatedFormKey")
                .withNewCandidateGroups(Arrays.asList("test", "test2"));

        ActivityMigrationMapping oneToManyMapping = ActivityMigrationMapping
                .createMappingFor("originalActivity2", Arrays.asList("newActivity2.1", "newActivity2.2"))
                .withLocalVariableForAllActivities("var1ForNewActivity2.x", "varValue")
                .withLocalVariableForAllActivities("var2ForNewActivity2.x", 1234.567);

        HashMap<String, Map<String, Object>> activityLocalVariables = new HashMap<>() {

            {
                put("newActivity1", new HashMap<>() {

                    {
                        put("varForNewActivity1", "varValue");
                    }
                });
                put("newActivity3", new HashMap<>() {

                    {
                        put("varForNewActivity3", 9876);
                    }
                });
                put("newActivity2.1", new HashMap<>() {

                    {
                        put("var1ForNewActivity2.x", "varValue");
                        put("var2ForNewActivity2.x", 1234.567);
                    }
                });
                put("newActivity2.2", new HashMap<>() {

                    {
                        put("var1ForNewActivity2.x", "varValue");
                        put("var2ForNewActivity2.x", 1234.567);
                    }
                });
            }
        };

        HashMap<String, Object> processInstanceVariables = new HashMap<>() {

            {
                put("processVar1", "varValue1");
                put("processVar2", 456.789);
            }
        };

        String jsonAsStr = IoUtil.readFileAsString("org/flowable/engine/test/api/runtime/migration/completeProcessInstanceMigrationDocument.json");

        ProcessInstanceMigrationDocument migrationDocument = ProcessInstanceMigrationDocumentImpl.fromJson(jsonAsStr);
        assertThat(migrationDocument.getMigrateToProcessDefinitionId()).isEqualTo(definitionId);
        assertThat(migrationDocument.getMigrateToProcessDefinitionKey()).isEqualTo(definitionKey);
        assertThat(migrationDocument.getMigrateToProcessDefinitionVersion()).isEqualTo(definitionVer);
        assertThat(migrationDocument.getMigrateToProcessDefinitionTenantId()).isEqualTo(definitionTenantId);
        
        assertActivityMappings(migrationDocument, Arrays.asList(oneToOneMapping, oneToManyMapping, manyToOneMapping));

        assertThat(migrationDocument.getActivitiesLocalVariables()).isEqualTo(activityLocalVariables);
        assertThat(migrationDocument.getProcessInstanceVariables()).isEqualTo(processInstanceVariables);
        assertThat(migrationDocument.getPreUpgradeScript())
                .usingRecursiveComparison()
                .isEqualTo(new Script("groovy", "1+1"));
        assertThat(migrationDocument.getPostUpgradeScript())
                .usingRecursiveComparison()
                .isEqualTo(new Script("groovy", "2+2"));
    }

    @Test
    public void testSerializeDeSerializeCompleteProcessInstanceMigrationDocumentForDefinitionId() {

        String definitionId = "someProcessId";

        HashMap<String, Map<String, Object>> activityLocalVariables = new HashMap<>() {

            {
                put("newActivity1", new HashMap<>() {

                    {
                        put("varForNewActivity1", "varValue");
                    }
                });
                put("newActivity3", new HashMap<>() {

                    {
                        put("varForNewActivity3", 9876);
                    }
                });
                put("newActivity2.1", new HashMap<>() {

                    {
                        put("var1ForNewActivity2.1", "varValue");
                        put("var2ForNewActivity2.1", 1234.567);
                    }
                });
                put("newActivity2.2", new HashMap<>() {

                    {
                        put("var1ForNewActivity2.2", "varValue");
                        put("var2ForNewActivity2.2", 1234.567);
                    }
                });
            }
        };

        Map<String, Object> varsForNewActivity2_1 = new HashMap<>() {

            {
                put("var1ForNewActivity2.1", "varValue");
                put("var2ForNewActivity2.1", 1234.567);
            }
        };

        Map<String, Object> varsForNewActivity2_2 = new HashMap<>() {

            {
                put("var1ForNewActivity2.2", "varValue");
                put("var2ForNewActivity2.2", 1234.567);
            }
        };

        HashMap<String, Object> processInstanceVariables = new HashMap<>() {

            {
                put("processVar1", "varValue1");
                put("processVar2", 456.789);
            }
        };
        ActivityMigrationMapping.OneToOneMapping oneToOneMapping = ActivityMigrationMapping.createMappingFor("originalActivity1", "newActivity1")
                .withLocalVariable("varForNewActivity1", "varValue")
                .withNewAssignee("kermit");
        ActivityMigrationMapping.ManyToOneMapping manyToOneMapping = ActivityMigrationMapping
                .createMappingFor(Arrays.asList("originalActivity3", "originalActivity4"), "newActivity3")
                .withLocalVariable("varForNewActivity3", 9876);
        ActivityMigrationMapping.OneToManyMapping oneToManyMapping = ActivityMigrationMapping
                .createMappingFor("originalActivity2", Arrays.asList("newActivity2.1", "newActivity2.2"))
                .withLocalVariablesForActivity("newActivity2.1", varsForNewActivity2_1)
                .withLocalVariablesForActivity("newActivity2.2", varsForNewActivity2_2);

        ProcessInstanceMigrationDocument document = new ProcessInstanceMigrationBuilderImpl(null)
                .migrateToProcessDefinition(definitionId)
                .preUpgradeScript(new Script("groovy", "1+1"))
                .postUpgradeScript(new Script("groovy", "2+2"))
                .addActivityMigrationMapping(oneToOneMapping)
                .addActivityMigrationMapping(oneToManyMapping)
                .addActivityMigrationMapping(manyToOneMapping)
                .withProcessInstanceVariable("processVar1", "varValue1")
                .withProcessInstanceVariable("processVar2", 456.789)
                .getProcessInstanceMigrationDocument();

        //Serialize the document as Json
        String serializedDocument = document.asJsonString();

        //DeSerialize the document
        ProcessInstanceMigrationDocument migrationDocument = ProcessInstanceMigrationDocumentImpl.fromJson(serializedDocument);

        assertThat(migrationDocument.getMigrateToProcessDefinitionId()).isEqualTo(definitionId);
        assertThat(migrationDocument.getMigrateToProcessDefinitionKey()).isNull();
        assertThat(migrationDocument.getMigrateToProcessDefinitionVersion()).isNull();
        assertThat(migrationDocument.getMigrateToProcessDefinitionTenantId()).isNull();
        assertThat(migrationDocument.getActivityMigrationMappings()).usingRecursiveFieldByFieldElementComparator()
                .containsAnyOf(oneToOneMapping, oneToManyMapping, manyToOneMapping);
        assertThat(migrationDocument.getActivitiesLocalVariables()).isEqualTo(activityLocalVariables);
        assertThat(migrationDocument.getProcessInstanceVariables()).isEqualTo(processInstanceVariables);
        assertThat(migrationDocument.getPreUpgradeScript().getLanguage()).isEqualTo("groovy");
        assertThat(migrationDocument.getPreUpgradeScript().getScript()).isEqualTo("1+1");
        assertThat(migrationDocument.getPostUpgradeScript().getLanguage()).isEqualTo("groovy");
        assertThat(migrationDocument.getPostUpgradeScript().getScript()).isEqualTo("2+2");
    }

    @Test
    public void preUpgradeJavaDelegateSerialization() {
        String definitionId = "someProcessId";

        ProcessInstanceMigrationDocument document = new ProcessInstanceMigrationBuilderImpl(null)
                .migrateToProcessDefinition(definitionId)
                .preUpgradeJavaDelegate("new javadelegate")
                .postUpgradeJavaDelegate("new post javadelegate")
                .getProcessInstanceMigrationDocument();

        //Serialize the document as Json
        String serializedDocument = document.asJsonString();

        //DeSerialize the document
        ProcessInstanceMigrationDocument migrationDocument = ProcessInstanceMigrationDocumentImpl.fromJson(serializedDocument);

        assertThat(migrationDocument.getMigrateToProcessDefinitionId()).isEqualTo(definitionId);
        assertThat(migrationDocument.getPreUpgradeJavaDelegate()).isEqualTo("new javadelegate");
        assertThat(migrationDocument.getPostUpgradeJavaDelegate()).isEqualTo("new post javadelegate");
    }

    @Test
    public void preUpgradeJavaDelegateExpressionSerialization() {
        String definitionId = "someProcessId";

        ProcessInstanceMigrationDocument document = new ProcessInstanceMigrationBuilderImpl(null)
                .migrateToProcessDefinition(definitionId)
                .preUpgradeJavaDelegateExpression("new expression")
                .postUpgradeJavaDelegateExpression("new post expression")
                .getProcessInstanceMigrationDocument();

        //Serialize the document as Json
        String serializedDocument = document.asJsonString();

        //DeSerialize the document
        ProcessInstanceMigrationDocument migrationDocument = ProcessInstanceMigrationDocumentImpl.fromJson(serializedDocument);

        assertThat(migrationDocument.getMigrateToProcessDefinitionId()).isEqualTo(definitionId);
        assertThat(migrationDocument.getPreUpgradeJavaDelegateExpression()).isEqualTo("new expression");
        assertThat(migrationDocument.getPostUpgradeJavaDelegateExpression()).isEqualTo("new post expression");
    }

    @Test
    void preUpgradeAllowsOneTaskOnly_ScriptExpression() {
        assertThatThrownBy(() -> new ProcessInstanceMigrationBuilderImpl(null)
                .migrateToProcessDefinition("testProcessDefinition")
                .preUpgradeScript(new Script("groovy", "1+1"))
                .preUpgradeJavaDelegateExpression("new Expression()")
                .getProcessInstanceMigrationDocument()
        )
                .isInstanceOf(FlowableIllegalArgumentException.class).
                hasMessage("Pre upgrade expression can't be set when another pre-upgrade task was already specified.");
    }

    @Test
    void postUpgradeAllowsOneTaskOnly_ScriptExpression() {
        assertThatThrownBy(() -> new ProcessInstanceMigrationBuilderImpl(null)
                .migrateToProcessDefinition("testProcessDefinition")
                .postUpgradeScript(new Script("groovy", "1+1"))
                .postUpgradeJavaDelegateExpression("new Expression()")
                .getProcessInstanceMigrationDocument()
        )
                .isInstanceOf(FlowableIllegalArgumentException.class).
                hasMessage("Post upgrade expression can't be set when another post-upgrade task was already specified.");
    }

    @Test
    void preUpgradeAllowsOneTaskOnly_ExpressionJavaDelegate() {
        assertThatThrownBy(() -> new ProcessInstanceMigrationBuilderImpl(null)
                .migrateToProcessDefinition("testProcessDefinition")
                .preUpgradeScript(new Script("groovy", "1+1"))
                .preUpgradeJavaDelegate("JavaDelegate")
                .getProcessInstanceMigrationDocument()
        )
                .isInstanceOf(FlowableIllegalArgumentException.class).
                hasMessage("Pre upgrade java delegate can't be set when another pre-upgrade task was already specified.");
    }

    @Test
    void postUpgradeAllowsOneTaskOnly_ExpressionJavaDelegate() {
        assertThatThrownBy(() -> new ProcessInstanceMigrationBuilderImpl(null)
                .migrateToProcessDefinition("testProcessDefinition")
                .postUpgradeScript(new Script("groovy", "1+1"))
                .postUpgradeJavaDelegate("JavaDelegate")
                .getProcessInstanceMigrationDocument()
        )
                .isInstanceOf(FlowableIllegalArgumentException.class).
                hasMessage("Post upgrade java delegate can't be set when another post-upgrade task was already specified.");
    }

    @Test
    public void testSerializeDuplicatedFromActivity() {

        String definitionId = "someProcessId";

        assertThatThrownBy(() ->
                new ProcessInstanceMigrationBuilderImpl(null)
                        .migrateToProcessDefinition(definitionId)
                        .addActivityMigrationMapping(
                                ActivityMigrationMapping.createMappingFor("originalActivity1", "newActivity1")
                                        .withLocalVariable("varForNewActivity1", "varValue"))
                        .addActivityMigrationMapping(ActivityMigrationMapping.createMappingFor("originalActivity1", "newActivity2"))
                        .addActivityMigrationMapping(
                                ActivityMigrationMapping.createMappingFor("originalActivity2", Arrays.asList("newActivity1", "newActivity2")))
                        .addActivityMigrationMapping(
                                ActivityMigrationMapping.createMappingFor(Arrays.asList("originalActivity2", "originalActivity3"), "newActivity3"))
                        .withProcessInstanceVariable("processVar1", "varValue1")
                        .getProcessInstanceMigrationDocument()
        )
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("From activity '[originalActivity1, originalActivity2]' is mapped more than once");
    }

    @Test
    public void testDeSerializeDuplicatedFromActivity() {

        String jsonAsStr = IoUtil
                .readFileAsString("org/flowable/engine/test/api/runtime/migration/duplicatedFromActivitiesInFromMappingMigrationDocument.json");

        assertThatThrownBy(() -> ProcessInstanceMigrationDocumentImpl.fromJson(jsonAsStr))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("From activity '[originalActivity1, originalActivity2]' is mapped more than once");
    }

    @Test
    public void testSerializeDeSerializeProcessInstanceMigrationDocumentForDefinitionKeyVersion() {

        String definitionKey = "MyProcessKey";
        int definitionVer = 5;
        String definitionTenantId = "admin";
        ActivityMigrationMapping.OneToOneMapping oneToOne1 = ActivityMigrationMapping.createMappingFor("originalActivity1", "newActivity1");
        ActivityMigrationMapping.OneToOneMapping oneToOne2 = ActivityMigrationMapping.createMappingFor("originalActivity2", "newActivity2");

        //Build a process migration document
        ProcessInstanceMigrationDocument document = new ProcessInstanceMigrationBuilderImpl(null)
                .migrateToProcessDefinition(definitionKey, definitionVer)
                .withMigrateToProcessDefinitionTenantId(definitionTenantId)
                .addActivityMigrationMapping(ActivityMigrationMapping.createMappingFor("originalActivity1", "newActivity1"))
                .addActivityMigrationMapping(ActivityMigrationMapping.createMappingFor("originalActivity2", "newActivity2"))
                .getProcessInstanceMigrationDocument();

        //Serialize the document as Json
        String serializedDocument = document.asJsonString();

        //DeSerialize the document
        ProcessInstanceMigrationDocument migrationDocument = ProcessInstanceMigrationDocumentImpl.fromJson(serializedDocument);

        assertThat(migrationDocument.getMigrateToProcessDefinitionId()).isNull();
        assertThat(migrationDocument.getMigrateToProcessDefinitionKey()).isEqualTo(definitionKey);
        assertThat(migrationDocument.getMigrateToProcessDefinitionVersion()).isEqualTo(definitionVer);
        assertThat(migrationDocument.getMigrateToProcessDefinitionTenantId()).isEqualTo(definitionTenantId);
        assertThat(migrationDocument.getActivityMigrationMappings()).usingRecursiveFieldByFieldElementComparator().containsExactly(oneToOne1, oneToOne2);
    }

    @Test
    public void testSerializeDeSerializeProcessInstanceMigrationDocumentWithVariables() {
        String definitionKey = "MyProcessKey";
        int definitionVer = 5;
        String definitionTenantId = "admin";

        ActivityMigrationMapping.OneToOneMapping oneToOne1 = ActivityMigrationMapping.createMappingFor("originalActivity1", "newActivity1")
                .withLocalVariables(Collections.singletonMap("variableString", "variableValue"));
        ActivityMigrationMapping.OneToOneMapping oneToOne2 = ActivityMigrationMapping.createMappingFor("originalActivity2", "newActivity2")
                .withLocalVariable("variableDouble", 12345.6789);

        HashMap<String, Object> processInstanceVars = new HashMap<>() {

            {
                put("instanceVar1", "stringValue");
                put("instanceVar2", 12345.6789);
            }
        };

        //Build a process migration document
        ProcessInstanceMigrationDocument document = new ProcessInstanceMigrationBuilderImpl(null)
                .migrateToProcessDefinition(definitionKey, definitionVer)
                .withMigrateToProcessDefinitionTenantId(definitionTenantId)
                .addActivityMigrationMapping(ActivityMigrationMapping.createMappingFor("originalActivity1", "newActivity1")
                        .withLocalVariables(Collections.singletonMap("variableString", "variableValue")))
                .addActivityMigrationMapping(
                        ActivityMigrationMapping.createMappingFor("originalActivity2", "newActivity2").withLocalVariable("variableDouble", 12345.6789))
                .withProcessInstanceVariable("instanceVar1", "stringValue")
                .withProcessInstanceVariable("instanceVar2", 12345.6789)
                .getProcessInstanceMigrationDocument();

        //Serialize the document as Json
        String serializedDocument = document.asJsonString();

        //DeSerialize the document
        ProcessInstanceMigrationDocument migrationDocument = ProcessInstanceMigrationDocumentImpl.fromJson(serializedDocument);

        assertThat(migrationDocument.getMigrateToProcessDefinitionId()).isNull();
        assertThat(migrationDocument.getMigrateToProcessDefinitionKey()).isEqualTo(definitionKey);
        assertThat(migrationDocument.getMigrateToProcessDefinitionVersion()).isEqualTo(definitionVer);
        assertThat(migrationDocument.getMigrateToProcessDefinitionTenantId()).isEqualTo(definitionTenantId);
        assertThat(migrationDocument.getActivityMigrationMappings()).usingRecursiveFieldByFieldElementComparator().containsExactly(oneToOne1, oneToOne2);
        assertThat(migrationDocument.getActivitiesLocalVariables())
                .containsKeys("newActivity1", "newActivity2")
                .containsEntry("newActivity1", (Collections.singletonMap("variableString", "variableValue")))
                .containsEntry("newActivity2", (Collections.singletonMap("variableDouble", 12345.6789)));
        assertThat(migrationDocument.getProcessInstanceVariables()).isEqualTo(processInstanceVars);
    }

    @Test
    public void testDeSerializeWithCallActivityProcessInstanceMigrationDocument() {

        String definitionId = "someProcessId";
        String definitionKey = "MyProcessKey";
        Integer definitionVer = 9;
        String definitionTenantId = "admin";

        //last occurrence of inSubProcessOfCallActivityId prevails
        ActivityMigrationMapping oneToOneMapping = ActivityMigrationMapping.createMappingFor("originalActivity1", "newActivity1")
                .inSubProcessOfCallActivityId("wrongCallActivity", -4)
                .inSubProcessOfCallActivityId("callActivityId")
                .withLocalVariable("varForNewActivity1", "varValue")
                .withNewAssignee("kermit");

        //inParentProcessOfCallActivityId and inSubProcess are mutually exclusive, last occurrence prevails
        ActivityMigrationMapping oneToManyMapping = ActivityMigrationMapping
                .createMappingFor("originalActivity2", Arrays.asList("newActivity2.1", "newActivity2.2"))
                .withLocalVariableForAllActivities("var1ForNewActivity2.x", "varValue")
                .withLocalVariableForAllActivities("var2ForNewActivity2.x", 1234.567)
                .inParentProcessOfCallActivityId("someCallActivityId")
                .inSubProcessOfCallActivityId("someCallActivityId", 2);

        //inParentProcessOfCallActivityId and inSubProcess are mutually exclusive, last occurrence prevails
        ActivityMigrationMapping manyToOneMapping = ActivityMigrationMapping
                .createMappingFor(Arrays.asList("originalActivity3", "originalActivity4"), "newActivity3")
                .withLocalVariable("varForNewActivity3", 9876)
                .inSubProcessOfCallActivityId("subProcKey", 2)
                .inParentProcessOfCallActivityId("someCallActivityId");

        HashMap<String, Map<String, Object>> activityLocalVariables = new HashMap<>() {

            {
                put("newActivity1", new HashMap<>() {

                    {
                        put("varForNewActivity1", "varValue");
                    }
                });
                put("newActivity3", new HashMap<>() {

                    {
                        put("varForNewActivity3", 9876);
                    }
                });
                put("newActivity2.1", new HashMap<>() {

                    {
                        put("var1ForNewActivity2.x", "varValue");
                        put("var2ForNewActivity2.x", 1234.567);
                    }
                });
                put("newActivity2.2", new HashMap<>() {

                    {
                        put("var1ForNewActivity2.x", "varValue");
                        put("var2ForNewActivity2.x", 1234.567);
                    }
                });
            }
        };

        HashMap<String, Object> processInstanceVariables = new HashMap<>() {

            {
                put("processVar1", "varValue1");
                put("processVar2", 456.789);
            }
        };

        String jsonAsStr = IoUtil.readFileAsString("org/flowable/engine/test/api/runtime/migration/withCallActivityProcessInstanceMigrationDocument.json");

        ProcessInstanceMigrationDocument migrationDocument = ProcessInstanceMigrationDocumentImpl.fromJson(jsonAsStr);
        assertThat(migrationDocument.getMigrateToProcessDefinitionId()).isEqualTo(definitionId);
        assertThat(migrationDocument.getMigrateToProcessDefinitionKey()).isEqualTo(definitionKey);
        assertThat(migrationDocument.getMigrateToProcessDefinitionVersion()).isEqualTo(definitionVer);
        assertThat(migrationDocument.getMigrateToProcessDefinitionTenantId()).isEqualTo(definitionTenantId);
        assertThat(migrationDocument.getActivityMigrationMappings()).usingRecursiveFieldByFieldElementComparator()
                .containsExactly(oneToOneMapping, oneToManyMapping, manyToOneMapping);
        assertThat(migrationDocument.getActivitiesLocalVariables()).isEqualTo(activityLocalVariables);
        assertThat(migrationDocument.getProcessInstanceVariables()).isEqualTo(processInstanceVariables);
    }
    
    @Test
    public void testSerializeDeSerializeProcessInstanceIdsToMigrate() {
        Set<String> processInstanceIds = new LinkedHashSet<>();
        processInstanceIds.add("procId1");
        processInstanceIds.add("procId2");
        processInstanceIds.add("procId3");

        ProcessInstanceMigrationDocument document = new ProcessInstanceMigrationBuilderImpl(null)
                .migrateToProcessDefinition("targetDefId")
                .withProcessInstanceIdsToMigrate(processInstanceIds)
                .addActivityMigrationMapping(ActivityMigrationMapping.createMappingFor("act1", "act2"))
                .getProcessInstanceMigrationDocument();

        String serializedDocument = document.asJsonString();

        ProcessInstanceMigrationDocument deserialized = ProcessInstanceMigrationDocumentImpl.fromJson(serializedDocument);

        assertThat(deserialized.getProcessInstanceIdsToMigrate()).containsExactly("procId1", "procId2", "procId3");
        assertThat(deserialized.getMigrateToProcessDefinitionId()).isEqualTo("targetDefId");
    }

    protected void assertActivityMappings(ProcessInstanceMigrationDocument migrationDocument, List<ActivityMigrationMapping> activityMigrationMappings) {
        assertThat(migrationDocument.getActivityMigrationMappings()).hasSize(activityMigrationMappings.size());
        for (int i = 0; i < migrationDocument.getActivityMigrationMappings().size(); i++) {
            ActivityMigrationMapping documentMapping = migrationDocument.getActivityMigrationMappings().get(i);
            ActivityMigrationMapping comparisonMapping = activityMigrationMappings.get(i);
            
            assertThat(documentMapping.getFromActivityIds()).isEqualTo(comparisonMapping.getFromActivityIds());
            assertThat(documentMapping.getToActivityIds()).isEqualTo(comparisonMapping.getToActivityIds());
            
            if (documentMapping instanceof SingleToActivityOptions) {
                SingleToActivityOptions<?> documentOptions = (SingleToActivityOptions<?>) documentMapping;
                SingleToActivityOptions<?> comparisonOptions = (SingleToActivityOptions<?>) comparisonMapping;
                assertThat(documentOptions.getWithNewName()).isEqualTo(comparisonOptions.getWithNewName());
                assertThat(documentOptions.getWithNewDueDate()).isEqualTo(comparisonOptions.getWithNewDueDate());
                assertThat(documentOptions.getWithNewPriority()).isEqualTo(comparisonOptions.getWithNewPriority());
                assertThat(documentOptions.getWithNewCategory()).isEqualTo(comparisonOptions.getWithNewCategory());
                assertThat(documentOptions.getWithNewFormKey()).isEqualTo(comparisonOptions.getWithNewFormKey());
                assertThat(documentOptions.getWithNewAssignee()).isEqualTo(comparisonOptions.getWithNewAssignee());
                assertThat(documentOptions.getWithNewOwner()).isEqualTo(comparisonOptions.getWithNewOwner());
                assertThat(documentOptions.getWithNewCandidateUsers()).isEqualTo(comparisonOptions.getWithNewCandidateUsers());
                assertThat(documentOptions.getWithNewCandidateGroups()).isEqualTo(comparisonOptions.getWithNewCandidateGroups());
            }
        }
    }

    @Test
    void invalidDocument() {
        assertThatThrownBy(() -> ProcessInstanceMigrationDocumentImpl.fromJson("{ secretContent"))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Error parsing Process Instance Migration Document")
                .hasCauseInstanceOf(JacksonException.class);
        assertThatThrownBy(() -> ProcessInstanceMigrationDocumentImpl.fromJson("{}"))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Process definition key cannot be null");
        assertThatThrownBy(() -> ProcessInstanceMigrationDocumentImpl.fromJson("{ \"toProcessDefinitionKey\": \"test\", \"toProcessDefinitionVersion\": -1 }"))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("Process definition version must be a positive number");
    }

    @ParameterizedTest
    @ValueSource(strings = { "1.5", "\"1\"", "true", "12345678901" })
    void versionThatIsNotAnInteger(String version) {
        assertThatThrownBy(() -> ProcessInstanceMigrationDocumentImpl.fromJson(
                "{ \"toProcessDefinitionKey\": \"test\", \"toProcessDefinitionVersion\": " + version + " }"))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("toProcessDefinitionVersion has to be an integer");
    }

    @Test
    void versionThatIsNull() {
        ProcessInstanceMigrationDocument document = ProcessInstanceMigrationDocumentImpl.fromJson(
                "{ \"toProcessDefinitionKey\": \"test\", \"toProcessDefinitionVersion\": null }");

        assertThat(document.getMigrateToProcessDefinitionVersion()).isNull();
    }

    @Test
    void activityMappingWithoutFromOrTo() {
        assertThatThrownBy(() -> ProcessInstanceMigrationDocumentImpl.fromJson(
                "{ \"toProcessDefinitionId\": \"test\", \"activityMappings\": [ { \"fromActivityId\": \"task1\" } ] }"))
                .isInstanceOf(FlowableIllegalArgumentException.class)
                .hasMessage("An activity mapping needs a fromActivityId or fromActivityIds and a toActivityId or toActivityIds. Only one of them can have multiple activities.");
    }
}
