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
package org.flowable.common.engine.impl.variable;

import java.util.Collection;
import java.util.Set;

import org.flowable.common.engine.api.FlowableIllegalArgumentException;
import org.flowable.common.engine.impl.context.Context;
import org.flowable.common.engine.impl.interceptor.CommandContext;

/**
 * Allows the engine to write variables that are reserved for it and read-only for regular callers.
 * The allowance is scoped to a variable scope id and a set of variable names, and only lasts for the duration of the write.
 */
public class ReservedVariableUtil {

    protected static final String RESERVED_VARIABLE_WRITE_ATTRIBUTE = "flowable.reservedVariableWrite";

    protected record ReservedVariableWrite(String scopeId, Set<String> variableNames) {
    }

    public static void executeReservedVariableWrite(String scopeId, String variableName, Runnable write) {
        executeReservedVariableWrite(scopeId, Set.of(variableName), write);
    }

    public static void executeReservedVariableWrite(String scopeId, Collection<String> variableNames, Runnable write) {
        CommandContext commandContext = Context.getCommandContext();
        if (commandContext == null) {
            write.run();
            return;
        }

        Object previous = commandContext.getAttribute(RESERVED_VARIABLE_WRITE_ATTRIBUTE);
        commandContext.addAttribute(RESERVED_VARIABLE_WRITE_ATTRIBUTE, new ReservedVariableWrite(scopeId, Set.copyOf(variableNames)));
        try {
            write.run();
        } finally {
            if (previous == null) {
                commandContext.removeAttribute(RESERVED_VARIABLE_WRITE_ATTRIBUTE);
            } else {
                commandContext.addAttribute(RESERVED_VARIABLE_WRITE_ATTRIBUTE, previous);
            }
        }
    }

    public static boolean isReservedVariableWrite(String scopeId, String variableName) {
        CommandContext commandContext = Context.getCommandContext();
        if (commandContext == null) {
            return false;
        }

        Object attribute = commandContext.getAttribute(RESERVED_VARIABLE_WRITE_ATTRIBUTE);
        if (attribute instanceof ReservedVariableWrite reservedVariableWrite) {
            return reservedVariableWrite.scopeId() != null && reservedVariableWrite.scopeId().equals(scopeId) && reservedVariableWrite.variableNames().contains(variableName);
        }
        return false;
    }

    public static FlowableIllegalArgumentException createReservedVariableException(String variableName) {
        return new FlowableIllegalArgumentException("Variable '" + variableName + "' is read-only and cannot be modified");
    }
}
