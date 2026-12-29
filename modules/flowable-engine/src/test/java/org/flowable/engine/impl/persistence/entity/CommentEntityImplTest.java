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
package org.flowable.engine.impl.persistence.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class CommentEntityImplTest {

    protected static final String MESSAGE = "Gr\u00fc\u00dfe \u4f60\u597d";

    @Test
    void fullMessageIsWrittenAsUtf8() {
        CommentEntityImpl comment = new CommentEntityImpl();
        comment.setFullMessage(MESSAGE);

        assertThat(comment.getFullMessageBytes()).isEqualTo(MESSAGE.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void fullMessageIsReadAsUtf8() {
        CommentEntityImpl comment = new CommentEntityImpl();
        comment.setFullMessageBytes(MESSAGE.getBytes(StandardCharsets.UTF_8));

        assertThat(comment.getFullMessage()).isEqualTo(MESSAGE);
    }

    @Test
    void fullMessageCanBeNull() {
        CommentEntityImpl comment = new CommentEntityImpl();
        comment.setFullMessage("test");
        comment.setFullMessageBytes(null);

        assertThat(comment.getFullMessage()).isNull();
        assertThat(comment.getFullMessageBytes()).isNull();
    }
}
