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
package org.flowable.cmmn.engine.impl.repository;

import org.apache.commons.lang3.StringUtils;
import org.flowable.cmmn.api.repository.CaseDefinition;
import org.flowable.cmmn.engine.CmmnEngineConfiguration;
import org.flowable.cmmn.engine.impl.deployer.CmmnDeploymentManager;
import org.flowable.cmmn.engine.impl.persistence.entity.CaseDefinitionEntity;
import org.flowable.cmmn.engine.impl.persistence.entity.CmmnDeploymentEntity;
import org.flowable.cmmn.engine.impl.persistence.entity.deploy.CaseDefinitionCacheEntry;
import org.flowable.cmmn.engine.impl.util.CommandContextUtil;
import org.flowable.cmmn.model.Case;
import org.flowable.cmmn.model.CmmnModel;
import org.flowable.common.engine.api.scope.ScopeTypes;
import org.flowable.common.engine.impl.el.DefinitionVariableContainer;

/**
 * @author Joram Barrez
 */
public class CaseDefinitionUtil {
    
    public static CaseDefinition getCaseDefinition(String caseDefinitionId) {
        CmmnDeploymentManager deploymentManager = CommandContextUtil.getCmmnEngineConfiguration().getDeploymentManager();
        CaseDefinitionCacheEntry cacheEntry = deploymentManager.getCaseDefinitionCache().get(caseDefinitionId);
        return getCaseDefinition(caseDefinitionId, deploymentManager, cacheEntry);
    }

    public static String getDefinitionDeploymentId(String caseDefinitionId) {
        return getDefinitionDeploymentId(caseDefinitionId, CommandContextUtil.getCmmnEngineConfiguration());
    }

    public static String getDefinitionDeploymentId(String caseDefinitionId, CmmnEngineConfiguration cmmnEngineConfiguration) {
        CmmnDeploymentManager deploymentManager = cmmnEngineConfiguration.getDeploymentManager();
        CaseDefinitionCacheEntry cacheEntry = deploymentManager.getCaseDefinitionCache().get(caseDefinitionId);
        CaseDefinition caseDefinition = getCaseDefinition(caseDefinitionId, deploymentManager, cacheEntry);
        return getDefinitionDeploymentId(caseDefinition, cmmnEngineConfiguration);
    }

    public static String getDefinitionDeploymentId(CaseDefinition caseDefinition, CmmnEngineConfiguration cmmnEngineConfiguration) {
        CmmnDeploymentManager deploymentManager = cmmnEngineConfiguration.getDeploymentManager();
        String parentDeploymentId = getParentDeploymentId(caseDefinition);
        if (parentDeploymentId == null) {
            // A case definition loaded from the database does not have the parent deployment id, the cached one has it
            CaseDefinitionCacheEntry cacheEntry = deploymentManager.getCaseDefinitionCache().get(caseDefinition.getId());
            if (cacheEntry != null) {
                parentDeploymentId = getParentDeploymentId(cacheEntry.getCaseDefinition());
            }
        }

        if (parentDeploymentId != null) {
            return parentDeploymentId;
        }

        CmmnDeploymentEntity caseDeployment = deploymentManager.getDeploymentEntityManager().findById(caseDefinition.getDeploymentId());
        if (StringUtils.isEmpty(caseDeployment.getParentDeploymentId())) {
            return caseDefinition.getDeploymentId();
        }
        return caseDeployment.getParentDeploymentId();
    }

    protected static String getParentDeploymentId(CaseDefinition caseDefinition) {
        if (caseDefinition instanceof CaseDefinitionEntity caseDefinitionEntity
                && StringUtils.isNotEmpty(caseDefinitionEntity.getParentDeploymentId())) {
            return caseDefinitionEntity.getParentDeploymentId();
        }
        return null;
    }
    
    protected static CaseDefinition getCaseDefinition(String caseDefinitionId, CmmnDeploymentManager deploymentManager, CaseDefinitionCacheEntry cacheEntry) {
        if (cacheEntry != null) {
            return cacheEntry.getCaseDefinition();
        }
        return deploymentManager.findDeployedCaseDefinitionById(caseDefinitionId);
    }

    /**
     * For evaluating an expression of the case definition when there is no case instance, e.g. during the deployment or before an instance is started.
     */
    public static DefinitionVariableContainer createVariableContainer(CaseDefinition caseDefinition) {
        return new DefinitionVariableContainer(caseDefinition.getId(), caseDefinition.getKey(), caseDefinition.getDeploymentId(),
                ScopeTypes.CMMN, caseDefinition.getTenantId());
    }

    public static CmmnModel getCmmnModel(String caseDefinitionId) {
        CmmnDeploymentManager deploymentManager = CommandContextUtil.getCmmnEngineConfiguration().getDeploymentManager();
        CaseDefinitionCacheEntry cacheEntry = deploymentManager.getCaseDefinitionCache().get(caseDefinitionId);
        if (cacheEntry != null) {
            return cacheEntry.getCmmnModel();
        }
        deploymentManager.findDeployedCaseDefinitionById(caseDefinitionId);
        return deploymentManager.getCaseDefinitionCache().get(caseDefinitionId).getCmmnModel();
    }

    public static Case getCase(String caseDefinitionId) {
        return getCmmnModel(caseDefinitionId).getPrimaryCase();
    }

}
