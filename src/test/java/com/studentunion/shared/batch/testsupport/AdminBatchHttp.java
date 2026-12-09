package com.studentunion.shared.batch.testsupport;

import java.util.List;
import java.util.UUID;

import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.shared.batch.VersionedTarget;
import com.studentunion.shared.web.city.CityContextResolver;
import com.studentunion.shared.web.testsupport.AdminWriteHttp;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** 通过真实安全链提交批量请求，同时验证管理入口忽略无效城市头。 */
public abstract class AdminBatchHttp extends AdminWriteHttp {

    /** 路径相对管理端根路径，正文由对应批量契约决定。 */
    protected ResultActions batch(String path, JsonNode request) throws Exception {
        return write(post(ADMIN + path).header(CityContextResolver.CITY_HEADER, "INVALID"), request);
    }

    /** 版本化目标以调用方给定的顺序交付。 */
    protected ResultActions batch(String path, ObjectNode fields, List<VersionedTarget<UUID>> items) throws Exception {
        fields.set("items", json.valueToTree(items));
        return batch(path, fields);
    }

    /** SQL 样本的初始聚合版本为零。 */
    protected static VersionedTarget<UUID> target(UUID id) {
        return new VersionedTarget<>(id, 0L);
    }
}
