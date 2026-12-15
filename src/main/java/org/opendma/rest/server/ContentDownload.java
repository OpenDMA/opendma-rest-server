package org.opendma.rest.server;

import org.opendma.api.OdmaContent;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

final class ContentDownload {

    private ContentDownload() {
    }

    static ResponseEntity<InputStreamResource> response(OdmaContent content) {
        long size = content.getSize();
        ResponseEntity.BodyBuilder response = ResponseEntity.ok()
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                .header("Pragma", "no-cache")
                .header("Expires", "0")
                .contentType(MediaType.APPLICATION_OCTET_STREAM);
        if (size >= 0) {
            response.contentLength(size);
        }
        return response.body(new InputStreamResource(content.getStream()));
    }
}
