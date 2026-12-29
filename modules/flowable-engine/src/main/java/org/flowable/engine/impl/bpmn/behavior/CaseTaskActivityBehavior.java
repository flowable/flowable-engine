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

package org.flowable.engine.impl.bpmn.behavior;

import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.flowable.bpmn.model.CaseServiceTask;
import org.flowable.common.engine.api.FlowableConflictException;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.constant.ReferenceTypes;
import org.flowable.common.engine.api.delegate.BusinessError;
import org.flowable.common.engine.api.delegate.Expression;
import org.flowable.common.engine.api.scope.ScopeTypes;
import org.flowable.common.engine.api.variable.VariableContainer;
import org.flowable.common.engine.impl.el.ExpressionManager;
import org.flowable.common.engine.impl.interceptor.CommandContext;
import org.flowable.common.engine.impl.util.JsonUtil;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.impl.bpmn.helper.ErrorPropagation;
import org.flowable.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.flowable.engine.impl.cmmn.CaseInstanceService;
import org.flowable.engine.impl.delegate.SubProcessActivityBehavior;
import org.flowable.engine.impl.persistence.entity.ExecutionEntity;
import org.flowable.engine.impl.persistence.entity.ExecutionEntityManager;
import org.flowable.engine.impl.util.CommandContextUtil;
import org.flowable.engine.impl.util.EntityLinkUtil;
import org.flowable.engine.impl.util.IOParameterUtil;
import org.flowable.engine.impl.util.ProcessDefinitionUtil;
import org.flowable.engine.interceptor.ChildInstanceInParametersContext;
import org.flowable.engine.interceptor.ChildInstanceOutParametersContext;
import org.flowable.engine.interceptor.ChildInstanceParametersInterceptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Start a CMMN case with the case service task
 *
 * @author Tijs Rademakers
 * @author Joram Barrez
 */
public class CaseTaskActivityBehavior extends AbstractBpmnActivityBehavior implements SubProcessActivityBehavior {

    private static final Logger LOGGER = LoggerFactory.getLogger(CaseTaskActivityBehavior.class);

    private static final long serialVersionUID = 1L;

    @Override
    public void execute(DelegateExecution execution) {

        ExecutionEntity executionEntity = (ExecutionEntity) execution;
        CaseServiceTask caseServiceTask = (CaseServiceTask) executionEntity.getCurrentFlowElement();

        CommandContext commandContext = CommandContextUtil.getCommandContext();

        ProcessEngineConfigurationImpl processEngineConfiguration = CommandContextUtil.getProcessEngineConfiguration(commandContext);
        ExecutionEntityManager executionEntityManager = CommandContextUtil.getExecutionEntityManager(commandContext);
        ExpressionManager expressionManager = processEngineConfiguration.getExpressionManager();
        CaseInstanceService caseInstanceService = processEngineConfiguration.getCaseInstanceService();
        
        if (caseInstanceService == null) {
            throw new FlowableException("To use the case service task a CaseInstanceService implementation needs to be available in the process engine configuration");
        }

        String businessKey = null;
        if (!StringUtils.isEmpty(caseServiceTask.getBusinessKey())) {
            Expression expression = expressionManager.createExpression(caseServiceTask.getBusinessKey());
            businessKey = expression.getValue(execution).toString();

        } else if (caseServiceTask.isInheritBusinessKey()) {
            ExecutionEntity processInstance = executionEntityManager.findById(execution.getProcessInstanceId());
            businessKey = processInstance.getBusinessKey();
        }
        
        String caseInstanceName = null;
        if (StringUtils.isNotEmpty(caseServiceTask.getCaseInstanceName())) {
            Expression caseInstanceNameExpression = expressionManager.createExpression(caseServiceTask.getCaseInstanceName());
            caseInstanceName = caseInstanceNameExpression.getValue(execution).toString();
        }
        
        Map<String, Object> inParameters = new HashMap<>();
        Map<String, Object> transientVariables = new HashMap<>();

        if (caseServiceTask.isInheritVariables()) {
            // Inherit all variables from the parent. Explicit in parameters are
            // applied afterwards, so they take precedence over the inherited persistent variables.
            // Transient variables are kept transient in the child so they are not persisted
            // JSON variables are deep copied so the parent and child don't share the same instance
            Map<String, Object> executionTransientVariables = execution.getTransientVariables();
            for (Map.Entry<String, Object> entry : execution.getVariables().entrySet()) {
                String variableName = entry.getKey();
                Object variableValue = JsonUtil.deepCopyIfJson(entry.getValue());
                if (executionTransientVariables.containsKey(variableName)) {
                    transientVariables.put(variableName, variableValue);
                } else {
                    inParameters.put(variableName, variableValue);
                }
            }
        }

        // copy process variables
        IOParameterUtil.processInParameters(caseServiceTask.getInParameters(), execution, inParameters::put, inParameters::put, expressionManager);

        ChildInstanceParametersInterceptor childInstanceParametersInterceptor = processEngineConfiguration.getChildInstanceParametersInterceptor();
        if (childInstanceParametersInterceptor != null) {
            childInstanceParametersInterceptor.afterInParameters(new ChildInstanceInParametersContext(execution, caseServiceTask, inParameters,
                    transientVariables));
        }

        String caseInstanceId = caseInstanceService.generateNewCaseInstanceId();

        if (StringUtils.isNotEmpty(caseServiceTask.getCaseInstanceIdVariableName())) {
            Expression expression = expressionManager.createExpression(caseServiceTask.getCaseInstanceIdVariableName());
            String idVariableName = (String) expression.getValue(execution);
            if (StringUtils.isNotEmpty(idVariableName)) {
                execution.setVariable(idVariableName, caseInstanceId);
            }
        }
        
        String caseDefinitionKey = getCaseDefinitionKey(caseServiceTask.getCaseDefinitionKey(), execution, expressionManager);

        String parentDeploymentId = null;
        if (caseServiceTask.isSameDeployment()) {
            parentDeploymentId = ProcessDefinitionUtil.getDefinitionDeploymentId(execution.getProcessDefinitionId(), processEngineConfiguration);
        }

        // Resolve the case definition first so we can check its history level for the entity links
        String caseDefinitionId = caseInstanceService.resolveCaseDefinitionId(caseDefinitionKey,
                execution.getTenantId(), caseServiceTask.isFallbackToDefaultTenant(), parentDeploymentId);

        if (processEngineConfiguration.isEnableEntityLinks()) {
            boolean createHistoricEntityLinks = caseInstanceService.isHistoryEnabledForCaseDefinitionId(caseDefinitionId);

            EntityLinkUtil.createEntityLinks(execution.getProcessInstanceId(), execution.getId(), caseServiceTask.getId(),
                    caseInstanceId, ScopeTypes.CMMN, createHistoricEntityLinks);
        }

        try {
            caseInstanceService.startCaseInstance(caseDefinitionId, caseInstanceId,
                    caseInstanceName, businessKey, execution.getId(), execution.getTenantId(), inParameters, transientVariables);
        } catch (BusinessError businessError) {
            // An uncaught BusinessError from the child CMMN case propagates as a BPMN error.
            // Clean up the orphaned child case instance, then propagate.
            caseInstanceService.deleteCaseInstanceWithoutAgenda(caseInstanceId);
            ErrorPropagation.propagateError(businessError, execution);
            return;
        }

        // Bidirectional storing of reference to avoid queries later on
        executionEntity.setReferenceId(caseInstanceId);
        executionEntity.setReferenceType(ReferenceTypes.EXECUTION_CHILD_CASE);
    }

    protected String getCaseDefinitionKey(String caseDefinitionKeyExpression, VariableContainer variableContainer, ExpressionManager expressionManager) {
        if (StringUtils.isNotEmpty(caseDefinitionKeyExpression)) {
            return (String) expressionManager.createExpression(caseDefinitionKeyExpression).getValue(variableContainer);
        } else {
            return caseDefinitionKeyExpression;
        }
    }
    
    @Override
    public void completing(DelegateExecution execution, DelegateExecution subProcessInstance) throws Exception {
        // not used
    }
    
    @Override
    public void completed(DelegateExecution execution) throws Exception {
        // not used
    }
    
    public void triggerCaseTaskAndLeave(DelegateExecution execution, Map<String, Object> variables) {
        triggerCaseTaskAndLeave(execution, variables, null);
    }

    public void triggerCaseTaskAndLeave(DelegateExecution execution, Map<String, Object> variables, VariableContainer childCaseInstance) {
        triggerCaseTask(execution, variables, childCaseInstance);
        leave(execution);
    }

    public void triggerCaseTask(DelegateExecution execution, Map<String, Object> variables) {
        triggerCaseTask(execution, variables, null);
    }

    /**
     * @param variables the values of the out parameters, already evaluated against the child case instance
     * @param childCaseInstance the completed child case instance, passed to the {@link ChildInstanceParametersInterceptor};
     *         the interceptor is not called when it is null
     */
    public void triggerCaseTask(DelegateExecution execution, Map<String, Object> variables, VariableContainer childCaseInstance) {
        execution.setVariables(variables);
        ExecutionEntity executionEntity = (ExecutionEntity) execution;

        if (executionEntity.isSuspended() || ProcessDefinitionUtil.isProcessDefinitionSuspended(execution.getProcessDefinitionId())) {
            throw new FlowableConflictException("Cannot complete case task. Parent process instance " + executionEntity + " is suspended");
        }

        ChildInstanceParametersInterceptor childInstanceParametersInterceptor = CommandContextUtil.getProcessEngineConfiguration()
                .getChildInstanceParametersInterceptor();
        if (childInstanceParametersInterceptor != null && childCaseInstance != null) {
            childInstanceParametersInterceptor.afterOutParameters(new ChildInstanceOutParametersContext(execution,
                    executionEntity.getCurrentFlowElement(), childCaseInstance));
        }

        // Set the reference id and type to null since the execution could be reused
        executionEntity.setReferenceId(null);
        executionEntity.setReferenceType(null);
    }
}
