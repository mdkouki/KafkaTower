package com.lynra.kafkatower.content;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ContentSearchSettingsControllerTest {

    private final ContentSearchSettingsService service = mock(ContentSearchSettingsService.class);
    private final ContentSearchSettingsController controller = new ContentSearchSettingsController(service);

    @Test
    void getReturnsTheSettingsInEffect() {
        when(service.current()).thenReturn(ContentSearchSettings.DEFAULTS);

        assertEquals(ContentSearchSettings.DEFAULTS, controller.get());
    }

    @Test
    void putReturnsWhatWasSaved() {
        ContentSearchSettings custom = new ContentSearchSettings(128, 10, 20_000, 32, 2_000_000);
        when(service.save(custom)).thenReturn(custom);

        assertEquals(custom, controller.save(custom));
    }

    @Test
    void putOfInvalidSettingsIsUnprocessableWithTheReason() {
        ContentSearchSettings invalid = new ContentSearchSettings(0, 10, 20_000, 32, 2_000_000);
        when(service.save(invalid)).thenThrow(new IllegalArgumentException("Cache size must be between 1 and 8192 MB."));

        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> controller.save(invalid));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, e.getStatusCode());
        assertEquals("Cache size must be between 1 and 8192 MB.", e.getReason());
    }
}
