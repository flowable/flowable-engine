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
package org.flowable.dmn.engine.impl.util;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDefinition;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableFailureElement;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.api.scope.ScopeTypes;
import org.flowable.dmn.api.DecisionExecutionAuditContainer;
import org.flowable.dmn.engine.impl.el.ELExecutionContext;

/**
 * Helpers for the failure code and failure details of a failed decision execution.
 */
public class DmnFailureUtil {

    /**
     * Creates the exception for a decision that cannot be executed the way it is modeled.
     *
     * @param ruleIds the ids of the rules involved, unknown (null) ids are ignored. There is one detail per rule,
     * or a single detail without an element when no rule is known.
     */
    public static FlowableIllegalStateException createDecisionFailure(String message, String detailCode, ELExecutionContext context, String... ruleIds) {
        Set<String> knownRuleIds = new LinkedHashSet<>();
        for (String ruleId : ruleIds) {
            if (ruleId != null) {
                knownRuleIds.add(ruleId);
            }
        }

        List<FlowableFailureDetail> details = new ArrayList<>();
        for (String ruleId : knownRuleIds) {
            FlowableFailureDetail detail = createDetail(message, detailCode, context);
            detail.setElement(new FlowableFailureElement(ruleId, null));
            details.add(detail);
        }
        if (details.isEmpty()) {
            details.add(createDetail(message, detailCode, context));
        }

        FlowableIllegalStateException exception = new FlowableIllegalStateException(message);
        exception.setFailureCode(FlowableFailureCodes.DECISION_FAILED);
        exception.setFailureDetails(details);
        return exception;
    }

    /**
     * Sets the decision, and the element when it is known, on the details that do not have a definition.
     * A detail with a definition comes from something that was started by the decision, and its location is more precise.
     */
    public static void addMissingLocation(FlowableException exception, ELExecutionContext context, String elementId) {
        for (FlowableFailureDetail detail : exception.getFailureDetails()) {
            if (detail.getDefinition() == null) {
                detail.setDefinition(createDefinition(context));
                if (detail.getElement() == null && elementId != null) {
                    detail.setElement(new FlowableFailureElement(elementId, null));
                }
            }
        }
    }

    protected static FlowableFailureDetail createDetail(String message, String detailCode, ELExecutionContext context) {
        FlowableFailureDetail detail = new FlowableFailureDetail(detailCode, message);
        detail.setDefinition(createDefinition(context));
        return detail;
    }

    protected static FlowableFailureDefinition createDefinition(ELExecutionContext context) {
        DecisionExecutionAuditContainer auditContainer = context.getAuditContainer();
        return new FlowableFailureDefinition(null, auditContainer.getDecisionKey(), auditContainer.getDecisionName(), ScopeTypes.DMN);
    }
}
