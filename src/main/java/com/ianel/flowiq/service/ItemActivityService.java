/*
 * Copyright (c) 2026 IANEL Technologies. All rights reserved.
 * FLOWIQ: internal product of IANEL Technologies.
 */
package com.ianel.flowiq.service;

import com.ianel.flowiq.dto.ActivityDtos.AttachmentView;
import com.ianel.flowiq.dto.ActivityDtos.CommentView;
import com.ianel.flowiq.entity.ItemAttachment;
import com.ianel.flowiq.entity.ItemComment;
import com.ianel.flowiq.entity.WorkItem;
import com.ianel.flowiq.exception.ApiException;
import com.ianel.flowiq.repository.ItemAttachmentRepository;
import com.ianel.flowiq.repository.ItemAttachmentRepository.FileInfo;
import com.ianel.flowiq.repository.ItemCommentRepository;
import com.ianel.flowiq.security.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Comments and files on work items. Anyone who can see an item (a brand login: its own brand's) may comment on it
 * and add files, whatever its status; only owners and admins delete. Every comment, upload and delete goes to the
 * item's history with its date.
 */
@Service
@RequiredArgsConstructor
public class ItemActivityService {

    /** The files people may upload, by extension, with the type they are served as. */
    static final Map<String, String> FILE_TYPES = Map.ofEntries(
            Map.entry("pdf", "application/pdf"),
            Map.entry("png", "image/png"), Map.entry("jpg", "image/jpeg"), Map.entry("jpeg", "image/jpeg"),
            Map.entry("gif", "image/gif"), Map.entry("webp", "image/webp"), Map.entry("bmp", "image/bmp"),
            Map.entry("doc", "application/msword"),
            Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            Map.entry("xls", "application/vnd.ms-excel"),
            Map.entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            Map.entry("ppt", "application/vnd.ms-powerpoint"),
            Map.entry("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
            Map.entry("csv", "text/csv"), Map.entry("txt", "text/plain"), Map.entry("zip", "application/zip"));

    /** Shown in the browser instead of downloaded. */
    static final Set<String> VIEWABLE = Set.of("application/pdf", "image/png", "image/jpeg", "image/gif", "image/webp", "image/bmp");

    private final ItemService items;
    private final ItemCommentRepository comments;
    private final ItemAttachmentRepository files;
    private final HistoryService history;

    @Value("${app.upload.max-attachment-bytes:20971520}")
    private long maxBytes;

    @Transactional(readOnly = true)
    public List<CommentView> comments(AuthUser me, Long itemId) {
        items.load(me, itemId);
        Map<Long, List<AttachmentView>> byComment = files.infoByItem(itemId).stream()
                .filter(f -> f.commentId() != null)
                .collect(Collectors.groupingBy(FileInfo::commentId, Collectors.mapping(AttachmentView::of, Collectors.toList())));
        return comments.findByItemIdOrderByCreatedAtDescIdDesc(itemId).stream()
                .map(c -> CommentView.of(c, byComment.getOrDefault(c.getId(), List.of()))).toList();
    }

    @Transactional
    public CommentView addComment(AuthUser me, Long itemId, String body) {
        WorkItem w = items.load(me, itemId);
        ItemComment c = items.writeComment(me, w, body, null, null);
        return CommentView.of(c, List.of());
    }

    @Transactional
    public void deleteComment(AuthUser me, Long itemId, Long commentId) {
        MasterService.requireAdmin(me);
        WorkItem w = items.load(me, itemId);
        ItemComment c = comments.findById(commentId).filter(x -> x.getItemId().equals(itemId))
                .orElseThrow(() -> ApiException.notFound("Comment"));
        comments.delete(c);
        history.record(me, HistoryService.ITEM, w.getId(), w.getCode(), "DELETE_COMMENT", "Comment", c.getBody(), null);
    }

    @Transactional(readOnly = true)
    public List<AttachmentView> attachments(AuthUser me, Long itemId) {
        items.load(me, itemId);
        return files.infoByItem(itemId).stream().map(AttachmentView::of).toList();
    }

    @Transactional
    public AttachmentView upload(AuthUser me, Long itemId, MultipartFile file, String description, Long commentId) {
        WorkItem w = items.load(me, itemId);
        if (file == null || file.isEmpty()) throw ApiException.badRequest("Choose a file to upload");
        if (file.getSize() > maxBytes) {
            throw ApiException.badRequest("The file is too large (" + (maxBytes / 1024 / 1024) + " MB at most)");
        }
        if (commentId != null && comments.findById(commentId).filter(c -> c.getItemId().equals(itemId)).isEmpty()) {
            throw ApiException.notFound("Comment");
        }
        String name = file.getOriginalFilename() == null ? "file" : file.getOriginalFilename().replaceAll("[\\\\/:*?\"<>|]", "_").strip();
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
        String type = FILE_TYPES.get(ext);
        if (type == null) {
            throw ApiException.badRequest("This kind of file cannot be uploaded. Use PDF, Word, Excel, PowerPoint, an image"
                    + " (PNG, JPG, GIF, WEBP, BMP), CSV, TXT or ZIP.");
        }
        ItemAttachment a = new ItemAttachment();
        a.setItemId(itemId);
        a.setCommentId(commentId);
        a.setFileName(name.length() > 250 ? name.substring(name.length() - 250) : name);
        a.setContentType(type);
        try {
            a.setData(file.getBytes());
        } catch (IOException e) {
            throw ApiException.badRequest("The file could not be read");
        }
        a.setSizeBytes(a.getData().length);
        String d = UserService.blank(description);
        a.setDescription(d != null && d.length() > 300 ? d.substring(0, 300) : d);
        a.setUploadedBy(me.userId());
        a.setUploadedByName(me.name());
        files.save(a);
        history.record(me, HistoryService.ITEM, w.getId(), w.getCode(), "UPLOAD", "File", null,
                a.getFileName() + (a.getDescription() == null ? "" : " - " + a.getDescription()));
        return AttachmentView.of(new FileInfo(a.getId(), a.getItemId(), a.getCommentId(), a.getFileName(), a.getContentType(),
                a.getSizeBytes(), a.getDescription(), a.getUploadedBy(), a.getUploadedByName(), a.getUploadedAt()));
    }

    public record Download(FileInfo info, byte[] data, boolean viewable) {
    }

    @Transactional(readOnly = true)
    public Download download(AuthUser me, Long itemId, Long fileId) {
        items.load(me, itemId);
        FileInfo info = files.info(fileId).filter(f -> f.itemId().equals(itemId)).orElseThrow(() -> ApiException.notFound("File"));
        return new Download(info, files.data(fileId), VIEWABLE.contains(info.contentType()));
    }

    @Transactional
    public void deleteFile(AuthUser me, Long itemId, Long fileId) {
        MasterService.requireAdmin(me);
        WorkItem w = items.load(me, itemId);
        FileInfo info = files.info(fileId).filter(f -> f.itemId().equals(itemId)).orElseThrow(() -> ApiException.notFound("File"));
        files.deleteById(fileId);
        history.record(me, HistoryService.ITEM, w.getId(), w.getCode(), "DELETE_FILE", "File", info.fileName(), null);
    }
}
