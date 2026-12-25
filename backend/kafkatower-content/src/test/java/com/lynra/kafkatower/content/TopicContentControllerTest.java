package com.lynra.kafkatower.content;

import com.lynra.kafkatower.access.AllowAllTopicAccess;
import com.lynra.kafkatower.access.TopicAccess;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TopicContentControllerTest {

    @Mock
    private ContentSearchService search;
    @Mock
    private TopicSchemaRepository schemas;

    private TopicContentController controller;

    @BeforeEach
    void setUp() {
        controller = new TopicContentController(search, schemas, new AllowAllTopicAccess());
    }

    @Test
    void searchRequiresClusterAndTopic() {
        var req = new ContentSearchRequest(null, "t", null, null, null, null, null, null, null, null, null, null, null);
        var ex = assertThrows(ResponseStatusException.class, () -> controller.search(req, null));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    void validAvroSchemaIsStored() throws Exception {
        var file = new MockMultipartFile("file", "o.avsc", "application/json",
                "{\"type\":\"record\",\"name\":\"O\",\"fields\":[{\"name\":\"id\",\"type\":\"int\"}]}".getBytes(StandardCharsets.UTF_8));
        when(schemas.save(any(TopicSchema.class))).thenAnswer(i -> i.getArgument(0));

        var info = controller.putSchema("c", "t", ContentFormat.AVRO, null, file, null);

        assertEquals(ContentFormat.AVRO, info.format());
        verify(schemas).save(any(TopicSchema.class));
    }

    @Test
    void invalidSchemaIsRejectedAndNotStored() {
        var file = new MockMultipartFile("file", "o.avsc", "application/json", "{nope".getBytes(StandardCharsets.UTF_8));

        var ex = assertThrows(ResponseStatusException.class, () -> controller.putSchema("c", "t", ContentFormat.AVRO, null, file, null));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        verify(schemas, never()).save(any());
    }

    @Test
    void stringAndJsonFormatsTakeNoSchema() {
        var file = new MockMultipartFile("file", "x", "text/plain", "x".getBytes(StandardCharsets.UTF_8));
        var ex = assertThrows(ResponseStatusException.class, () -> controller.putSchema("c", "t", ContentFormat.JSON, null, file, null));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    void missingSchemaIs404() {
        when(schemas.findById("c::t")).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, controller.getSchema("c", "t", null).getStatusCode());
    }

    @Nested
    class WhenTheTopicIsNotAccessible {

        private final TopicAccess denyAll = mock(TopicAccess.class);

        @BeforeEach
        void denyTopic() {
            controller = new TopicContentController(search, schemas, denyAll);
        }

        @Test
        void searchIs404() {
            var req = new ContentSearchRequest("c", "t", null, null, null, null, null, null, null, null, null, null, null);

            var ex = assertThrows(ResponseStatusException.class, () -> controller.search(req, null));

            assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
            verifyNoInteractions(search);
        }

        @Test
        void schemaGetIs404WithoutLookingUpTheSchema() {
            var ex = assertThrows(ResponseStatusException.class, () -> controller.getSchema("c", "t", null));

            assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
            verifyNoInteractions(schemas);
        }

        @Test
        void schemaPutIs404AndStoresNothing() {
            var file = new MockMultipartFile("file", "o.avsc", "application/json", "{}".getBytes(StandardCharsets.UTF_8));

            var ex = assertThrows(ResponseStatusException.class,
                    () -> controller.putSchema("c", "t", ContentFormat.AVRO, null, file, null));

            assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
            verifyNoInteractions(schemas);
        }

        @Test
        void schemaDeleteIs404AndDeletesNothing() {
            var ex = assertThrows(ResponseStatusException.class, () -> controller.deleteSchema("c", "t", null));

            assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
            verifyNoInteractions(schemas);
        }
    }
}
