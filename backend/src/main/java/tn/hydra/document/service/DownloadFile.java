package tn.hydra.document.service;

import org.springframework.core.io.Resource;

/** A downloadable file: the bytes resource plus metadata for response headers. The type is always the one of {@link FileTypes}. */
public record DownloadFile(Resource resource, String fileName, String contentType) {

    public DownloadFile(Resource resource, String fileName) { this(resource, fileName, FileTypes.of(fileName)); }
}
