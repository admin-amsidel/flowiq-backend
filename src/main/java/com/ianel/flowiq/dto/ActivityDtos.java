/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.dto;

import com.ianel.flowiq.entity.ItemComment;
import com.ianel.flowiq.entity.ItemStatus;
import com.ianel.flowiq.repository.ItemAttachmentRepository.FileInfo;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

/** Comments and files on a work item. */
public final class ActivityDtos {

    private ActivityDtos() {
    }

    public record CommentRequest(@NotBlank(message = "Write the comment") @Size(max = 20000) String body) {
    }

    public record AttachmentView(Long id, Long commentId, String fileName, String contentType, long sizeBytes,
                                 String description, String uploadedBy, String uploadedByName, LocalDateTime uploadedAt) {

        public static AttachmentView of(FileInfo f) {
            return new AttachmentView(f.id(), f.commentId(), f.fileName(), f.contentType(), f.sizeBytes(), f.description(),
                    f.uploadedBy(), f.uploadedByName(), f.uploadedAt());
        }
    }

    /** A comment; statusFrom / statusTo are set when it was made with a status change. */
    public record CommentView(Long id, String body, ItemStatus statusFrom, String statusFromLabel, ItemStatus statusTo,
                              String statusToLabel, String createdBy, String createdByName, LocalDateTime createdAt,
                              List<AttachmentView> attachments) {

        public static CommentView of(ItemComment c, List<AttachmentView> files) {
            return new CommentView(c.getId(), c.getBody(), c.getStatusFrom(),
                    c.getStatusFrom() == null ? null : c.getStatusFrom().label(), c.getStatusTo(),
                    c.getStatusTo() == null ? null : c.getStatusTo().label(), c.getCreatedBy(), c.getCreatedByName(),
                    c.getCreatedAt(), files);
        }
    }
}
