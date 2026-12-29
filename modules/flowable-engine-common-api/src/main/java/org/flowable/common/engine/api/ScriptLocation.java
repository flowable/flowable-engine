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
package org.flowable.common.engine.api;

/**
 * A place in a script.
 * <p>
 * A script engine that does not replace an exception thrown by the code which a script calls can tell where the script has called that code
 * by adding an exception that implements this interface as {@link Throwable#addSuppressed(Throwable) suppressed} exception.
 */
public interface ScriptLocation {

    /**
     * The line in the script, starting at 1. Null when it is not known.
     */
    Integer getLine();

    /**
     * The column in the line, starting at 1. Null when it is not known.
     */
    Integer getColumn();
}
