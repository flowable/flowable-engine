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
package org.flowable.engine.impl.failure;

import java.util.Collections;

import org.apache.commons.lang3.StringUtils;
import org.flowable.bpmn.model.FlowElement;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableFailureCodes;
import org.flowable.common.engine.api.FlowableFailureDetail;
import org.flowable.common.engine.api.FlowableFailureElement;
import org.flowable.common.engine.api.delegate.BusinessError;
import org.flowable.common.engine.api.variable.VariableContainer;
import org.flowable.common.engine.impl.failure.FailureUtil;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.impl.util.CommandContextUtil;

/**
 * Helpers for the failures of a process.
 */
public class ProcessFailureUtil {

    /**
     * For a business error which was thrown at a point where no event of the process applies.
     * The returned exception is not a {@link BusinessError}, so that neither the process nor the parent which started it synchronously catches it.
     * See {@link FailureUtil#wrap(String, FlowableException)} for the exception to this.
     *
     * @param source what has thrown the error, used when the error does not have a message
     * @param flowElement the element to which the source belongs
     */
    public static FlowableException wrapUnhandledBusinessError(BusinessError error, String source, DelegateExecution execution, FlowElement flowElement) {
        setUnhandledFailureIfMissing(error, source, execution, flowElement);
        return FailureUtil.wrap(getUnhandledMessage(error, source), error);
    }

    /**
     * Sets the failure of a business error for which no event of the process applies, without changing how the error is thrown.
     *
     * @param source what has thrown the error, used when the error does not have a message
     * @param flowElement the element to which the source belongs
     */
    public static void setUnhandledFailureIfMissing(BusinessError error, String source, DelegateExecution execution, FlowElement flowElement) {
        FlowableFailureDetail detail = FailureUtil.createDetail(FlowableFailureCodes.DETAIL_BUSINESS_ERROR_UNHANDLED, getUnhandledMessage(error, source),
                execution, CommandContextUtil.getProcessEngineConfiguration().getFailureDetailEnhancer());
        detail.setElement(new FlowableFailureElement(flowElement.getId(), flowElement.getName()));
        FailureUtil.setScriptLocation(detail, error);
        if (FailureUtil.isFailureOfExpression(error, execution)) {
            // The expression only knows the current activity of the execution
            error.setFailureDetails(Collections.singletonList(detail));
        } else {
            FailureUtil.setFailureIfMissing(error, FlowableFailureCodes.BUSINESS_ERROR_UNHANDLED, detail);
        }
    }

    /**
     * For an instance that cannot continue because of the way the given element is modeled.
     */
    public static FlowableException createFailure(String message, String failureCode, String detailCode, String detailMessage,
            VariableContainer container, FlowElement flowElement) {
        return createFailure(message, null, failureCode, detailCode, detailMessage, container, flowElement);
    }

    public static FlowableException createFailure(String message, Throwable cause, String failureCode, String detailCode, String detailMessage,
            VariableContainer container, FlowElement flowElement) {
        FlowableFailureDetail detail = FailureUtil.createDetail(detailCode, detailMessage, container,
                CommandContextUtil.getProcessEngineConfiguration().getFailureDetailEnhancer());
        if (flowElement != null) {
            detail.setElement(new FlowableFailureElement(flowElement.getId(), flowElement.getName()));
        }
        return FailureUtil.createFailure(message, cause, failureCode, detail);
    }

    protected static String getUnhandledMessage(BusinessError error, String source) {
        return StringUtils.isNotEmpty(error.getMessage()) ? error.getMessage()
                : "Business error with code '" + error.getErrorCode() + "' thrown by the " + source;
    }

}
