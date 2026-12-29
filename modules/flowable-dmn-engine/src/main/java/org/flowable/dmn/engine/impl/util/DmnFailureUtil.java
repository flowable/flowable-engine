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
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDefinition;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableFailureElement;
import org.flowable.common.engine.api.FlowableIllegalStateException;
import org.flowable.common.engine.api.scope.ScopeTypes;
import org.flowable.dmn.api.DecisionExecutionAuditContainer;
import org.flowable.dmn.engine.impl.el.ELExecutionContext;
import org.flowable.dmn.model.InputClause;
import org.flowable.dmn.model.OutputClause;

/**
 * Helpers for the failure code and failure details of a failed decision execution.
 */
public class DmnFailureUtil {

    /**
     * Creates the exception for a decision that cannot be executed the way it is modeled.
     *
     * @param ruleNumbers the numbers of the rules involved. There is one detail per rule, or a single detail without an element when there is none.
     */
    public static FlowableIllegalStateException createDecisionFailure(String message, String detailCode, ELExecutionContext context, int... ruleNumbers) {
        List<FlowableFailureDetail> details = new ArrayList<>();
        for (int ruleNumber : ruleNumbers) {
            FlowableFailureDetail detail = createDetail(message, detailCode, context);
            detail.setElement(createRuleElement(ruleNumber));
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
     * A rule. The rules and columns do not need to have an id and nobody sees it in a decision table.
     * Therefore the id of the element is the position in the table, starting at 1: {@code rule-<rule>}.
     */
    protected static FlowableFailureElement createRuleElement(int ruleNumber) {
        return new FlowableFailureElement("rule-" + ruleNumber, null);
    }

    /**
     * The entry of an input column. The id is the position in the table, like the one of a rule: {@code rule-<rule>:input-<input>},
     * or {@code rule-<rule>:output-<output>} for an output. It cannot be mixed up with an id of the XML, that cannot contain a colon.
     */
    public static FlowableFailureElement createInputEntryElement(int ruleNumber, InputClause inputClause) {
        return new FlowableFailureElement("rule-" + ruleNumber + ":input-" + inputClause.getInputNumber(), inputClause.getLabel());
    }

    /**
     * The entry of an output column, see {@link #createInputEntryElement(int, InputClause)}.
     */
    public static FlowableFailureElement createOutputEntryElement(int ruleNumber, OutputClause outputClause) {
        String label = StringUtils.isNotEmpty(outputClause.getLabel()) ? outputClause.getLabel() : outputClause.getName();
        return new FlowableFailureElement("rule-" + ruleNumber + ":output-" + outputClause.getOutputNumber(), label);
    }

    /**
     * Sets the decision, and the element when it is known, on the details that do not have a definition.
     * A detail with a definition comes from something that was started by the decision, and its location is more precise.
     */
    public static void addMissingLocation(FlowableException exception, ELExecutionContext context, FlowableFailureElement element) {
        for (FlowableFailureDetail detail : exception.getFailureDetails()) {
            if (detail.getDefinition() == null) {
                detail.setDefinition(createDefinition(context));
                if (detail.getElement() == null) {
                    detail.setElement(element);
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
