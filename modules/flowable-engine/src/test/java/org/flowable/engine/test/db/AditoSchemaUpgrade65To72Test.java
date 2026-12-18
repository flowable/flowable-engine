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
package org.flowable.engine.test.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import org.flowable.common.engine.impl.AbstractEngineConfiguration;
import org.flowable.engine.ProcessEngine;
import org.flowable.engine.ProcessEngineConfiguration;
import org.flowable.engine.impl.test.TestHelper;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.Test;

class AditoSchemaUpgrade65To72Test {

    @Test
    void upgradesExisting65SchemaAndKeepsData() throws Exception {
        String url = "jdbc:h2:mem:adito-upgrade-" + System.nanoTime() + ";DB_CLOSE_DELAY=-1";
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
                Statement statement = connection.createStatement()) {
            executeScript(statement, "org/flowable/engine/test/db/adito65.h2.all.create.sql");
            statement.executeUpdate("insert into ACT_ID_USER (ID_, REV_, FIRST_, LAST_, EMAIL_, PWD_) "
                    + "values ('existing-user', 1, 'Existing', 'User', 'existing@example.org', 'pw')");
            try (ResultSet resultSet = statement.executeQuery(
                    "select VALUE_ from ACT_GE_PROPERTY where NAME_ = 'schema.version'")) {
                assertThat(resultSet.next()).isTrue();
                assertThat(resultSet.getString(1)).isEqualTo("6.5.0.6");
            }
        }

        ProcessEngine processEngine = ProcessEngineConfiguration.createStandaloneProcessEngineConfiguration()
                .setJdbcUrl(url)
                .setJdbcDriver("org.h2.Driver")
                .setJdbcUsername("sa")
                .setJdbcPassword("")
                .setDatabaseSchemaUpdate(AbstractEngineConfiguration.DB_SCHEMA_UPDATE_TRUE)
                .buildProcessEngine();
        try {
            assertThat(processEngine.getManagementService().getProperties()).containsEntry("schema.version", ProcessEngine.VERSION);
            assertThat(processEngine.getManagementService().getProperties().get("schema.history"))
                    .contains("upgrade(6.5.0.6->" + ProcessEngine.VERSION + ")");

            processEngine.getRepositoryService().createDeployment()
                    .addClasspathResource("org/flowable/engine/test/api/form/AditoFormExtensionsTest.testVisibilityAndLookup.bpmn20.xml")
                    .deploy();
            ProcessDefinition definition = processEngine.getRepositoryService().createProcessDefinitionQuery()
                    .processDefinitionKey("aditoFormExtensions").singleResult();
            assertThat(definition).isNotNull();

            ProcessInstance instance = processEngine.getRuntimeService().startProcessInstanceByKey("aditoFormExtensions");
            Task task = processEngine.getTaskService().createTaskQuery().processInstanceId(instance.getId()).singleResult();
            assertThat(task).isNotNull();
            assertThat(processEngine.getFormService().getTaskFormData(task.getId()).getFormProperties())
                    .extracting(property -> property.getId()).containsExactly("always");
            processEngine.getTaskService().complete(task.getId());
            assertThat(processEngine.getRuntimeService().createProcessInstanceQuery()
                    .processInstanceId(instance.getId()).singleResult()).isNull();
        } finally {
            processEngine.close();
        }

        try (Connection connection = DriverManager.getConnection(url, "sa", "");
                Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery(
                        "select FIRST_ from ACT_ID_USER where ID_ = 'existing-user'")) {
            assertThat(resultSet.next()).isTrue();
            assertThat(resultSet.getString(1)).isEqualTo("Existing");
        }
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
                Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery(
                        "select VALUE_ from ACT_ID_PROPERTY where NAME_ = 'schema.version'")) {
            assertThat(resultSet.next()).isTrue();
            assertThat(resultSet.getString(1)).isEqualTo(org.flowable.idm.engine.IdmEngine.VERSION);
        }
    }

    private static void executeScript(Statement statement, String resource) throws Exception {
        try (InputStream inputStream = AditoSchemaUpgrade65To72Test.class.getClassLoader().getResourceAsStream(resource)) {
            assertThat(inputStream).isNotNull();
            String script = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
            StringBuilder sql = new StringBuilder();
            for (String line : script.split("\\R")) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("--")) {
                    continue;
                }
                sql.append(line).append('\n');
                if (trimmed.endsWith(";")) {
                    statement.execute(sql.toString());
                    sql.setLength(0);
                }
            }
        }
    }
}
