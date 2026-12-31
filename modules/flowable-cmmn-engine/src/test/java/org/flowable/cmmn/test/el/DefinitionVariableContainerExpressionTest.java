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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.Map;

import org.flowable.cmmn.api.repository.CaseDefinition;
import org.flowable.cmmn.engine.test.CmmnDeployment;
import org.flowable.cmmn.test.FlowableCmmnTestCase;
import org.flowable.common.engine.impl.el.DefinitionVariableContainer;
import org.flowable.common.engine.impl.interceptor.EngineConfigurationConstants;
import org.flowable.form.api.FormEngineConfigurationApi;
import org.flowable.form.api.FormInfo;
import org.flowable.form.api.FormRepositoryService;
import org.flowable.form.api.FormService;
import org.flowable.form.api.FormSubmissionBuilder;
import org.flowable.identitylink.api.IdentityLink;
import org.junit.jupiter.api.Test;

/**
 * Tests the expressions of a case definition that are evaluated with a {@link DefinitionVariableContainer}, because there is no case instance.
 */
class DefinitionVariableContainerExpressionTest extends FlowableCmmnTestCase {

    @Test
    @CmmnDeployment
    void candidateStarters() {
        CaseDefinition caseDefinition = cmmnRepositoryService.createCaseDefinitionQuery().singleResult();

        assertThat(cmmnRepositoryService.getIdentityLinksForCaseDefinition(caseDefinition.getId()))
                .extracting(IdentityLink::getUserId, IdentityLink::getGroupId)
                .containsExactlyInAnyOrder(
                        tuple("candidateCaseUser", null),
                        tuple(null, "candidateCaseGroup")
                );
    }

    @Test
    @CmmnDeployment
    @SuppressWarnings({ "rawtypes", "unchecked" })
    void formFieldValidationOfStartForm() {
        CaseDefinition caseDefinition = cmmnRepositoryService.createCaseDefinitionQuery().singleResult();

        FormRepositoryService formRepositoryService = mock(FormRepositoryService.class);
        when(formRepositoryService.getFormModelByKeyAndParentDeploymentId("test", caseDefinition.getDeploymentId())).thenReturn(new FormInfo());
        FormSubmissionBuilder formSubmissionBuilder = mock(FormSubmissionBuilder.class, RETURNS_SELF);
        when(formSubmissionBuilder.extractVariables()).thenReturn(Collections.emptyMap());
        FormService formService = mock(FormService.class);
        when(formService.createFormSubmissionBuilder()).thenReturn(formSubmissionBuilder);
        FormEngineConfigurationApi formEngineConfiguration = mock(FormEngineConfigurationApi.class);
        when(formEngineConfiguration.getFormRepositoryService()).thenReturn(formRepositoryService);
        when(formEngineConfiguration.getFormService()).thenReturn(formService);

        Map engineConfigurations = cmmnEngineConfiguration.getEngineConfigurations();
        boolean originalFormFieldValidationEnabled = cmmnEngineConfiguration.isFormFieldValidationEnabled();
        engineConfigurations.put(EngineConfigurationConstants.KEY_FORM_ENGINE_CONFIG, formEngineConfiguration);
        cmmnEngineConfiguration.setFormFieldValidationEnabled(true);
        try {
            cmmnRuntimeService.createCaseInstanceBuilder().caseDefinitionId(caseDefinition.getId()).startWithForm();
        } finally {
            cmmnEngineConfiguration.setFormFieldValidationEnabled(originalFormFieldValidationEnabled);
            engineConfigurations.remove(EngineConfigurationConstants.KEY_FORM_ENGINE_CONFIG);
        }

        verify(formSubmissionBuilder).extractVariables();
        verify(formSubmissionBuilder, never()).validate();
    }

}
