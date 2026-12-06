package com.studentunion.catalog.web.admin.tag;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.studentunion.catalog.application.admin.tag.TagAdminView;
import com.studentunion.catalog.application.admin.tag.TagAdministration;
import com.studentunion.catalog.application.admin.tag.TagFields;
import com.studentunion.catalog.application.admin.tag.TagGroupAdminView;
import com.studentunion.catalog.application.admin.tag.TagGroupFields;
import com.studentunion.catalog.application.admin.tag.TagWriteResult;
import com.studentunion.catalog.infrastructure.admin.tag.AdminTagReader;
import com.studentunion.shared.order.OrderRequest;
import com.studentunion.shared.security.CurrentUserResolver;
import com.studentunion.shared.web.VersionedReasonRequest;

@RestController
@RequestMapping("/api/v1/admin")
class AdminTagsController {
    private final TagAdministration commands;
    private final AdminTagReader reads;
    private final CurrentUserResolver actors;

    AdminTagsController(TagAdministration commands, AdminTagReader reads, CurrentUserResolver actors) {
        this.commands = commands;
        this.reads = reads;
        this.actors = actors;
    }

    @PatchMapping("/tag-groups/order")
    List<TagGroupAdminView> reorderAdminTagGroups(@Valid @RequestBody OrderRequest request) {
        return commands.reorderGroups(request.items(), actors.resolve());
    }

    @PatchMapping("/tag-groups/{groupId}/tags/order")
    List<TagAdminView> reorderAdminTags(@PathVariable UUID groupId, @Valid @RequestBody OrderRequest request) {
        return commands.reorderTags(groupId, request.items(), actors.resolve());
    }

    @GetMapping("/tag-groups")
    List<TagGroupAdminView> groups() {
        return reads.groups();
    }

    @PostMapping("/tag-groups")
    @ResponseStatus(HttpStatus.CREATED)
    TagWriteResult createGroup(@Valid @RequestBody TagGroupFields fields) {
        return commands.createGroup(fields, actors.resolve());
    }

    @PutMapping("/tag-groups/{groupId}")
    TagWriteResult updateGroup(@PathVariable UUID groupId, @Valid @RequestBody TagGroupUpdate request) {
        return commands.reviseGroup(groupId, request.fields(), request.expectedVersion(), actors.resolve());
    }

    @PostMapping("/tags")
    @ResponseStatus(HttpStatus.CREATED)
    TagWriteResult createTag(@Valid @RequestBody TagFields fields) {
        return commands.createTag(fields, actors.resolve());
    }

    @PutMapping("/tags/{tagId}")
    TagWriteResult updateTag(@PathVariable UUID tagId, @Valid @RequestBody TagUpdate request) {
        return commands.reviseTag(tagId, request.fields(), request.expectedVersion(), actors.resolve());
    }

    @DeleteMapping("/tags/{tagId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAdminTag(@PathVariable UUID tagId, @Valid @RequestBody VersionedReasonRequest request) {
        commands.deleteTag(tagId, request.expectedVersion(), request.reason(), actors.resolve());
    }

    @DeleteMapping("/tag-groups/{groupId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAdminTagGroup(@PathVariable UUID groupId, @Valid @RequestBody VersionedReasonRequest request) {
        commands.deleteGroup(groupId, request.expectedVersion(), request.reason(), actors.resolve());
    }
}
