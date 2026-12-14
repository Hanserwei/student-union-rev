package com.studentunion.catalog.application.bundle.input;

import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;

import com.studentunion.shared.error.BusinessException;

/**
 * 严格读取清单对象。禁用隐式字符串与数字转换，并在每一层拒绝非白名单属性。
 * @param node 当前对象，不保存整份档案数组
 */
public record BundleFields(JsonNode node) {
    /** 未知字段也拒绝，避免拼错字段或核验字段被静默吞掉。 */
    public BundleFields only(String... allowed) {
        if (!node.isObject())
            throw new BusinessException("此项必须为 JSON 对象");
        Set<String> names = Set.of(allowed);
        for (String key : node.propertyNames()) {
            if (!names.contains(key))
                throw new BusinessException("不允许的清单字段 " + key + "，禁止传入核验、发布或版本字段");
        }
        return this;
    }

    /** 可省略的字典或配置块，缺省按空对象处理。 */
    public BundleFields object(String key) {
        return new BundleFields(node.has(key) ? node.path(key) : JsonNodeFactory.instance.objectNode());
    }

    /** 仅允许对象数组，调用方按子协议校验每个对象的字段。 */
    public List<BundleFields> objects(String key) {
        return array(key).stream().map(BundleFields::new).toList();
    }

    /** 编码列表不接受空白值或数字转文本，保留旧编号的原始大小写。 */
    public List<String> strings(String key) {
        return array(key).stream().map(item -> {
            String text = string(item, key);
            if (text.isBlank())
                throw new BusinessException(key + " 不允许空白编码");
            return text;
        }).toList();
    }

    /**
     * 必填文本不进行数字转换，也不把显式空值解释为默认值。
     * @throws BusinessException 缺省、空白、空值或类型不符，错误仅标识字段名
     */
    public String required(String key) {
        String value = text(key);
        if (value == null || value.isBlank())
            throw new BusinessException(key + " 必须填写");
        return value;
    }

    /** 缺省或显式空值均视为未填写。 */
    public @Nullable String text(String key) {
        JsonNode value = node.get(key);
        return value == null || value.isNull() ? null : string(value, key);
    }

    /** 展示文案使用空串作为默认值。 */
    public String description(String key) { return Objects.requireNonNullElse(text(key), ""); }

    /** 只接受能无损表示为 Java int 的 JSON 整数。 */
    public @Nullable Integer integer(String key) {
        JsonNode value = node.get(key);
        if (value == null || value.isNull())
            return null;
        if (!value.isIntegralNumber() || !value.canConvertToInt())
            throw new BusinessException(key + " 必须是整数");
        return value.intValue();
    }

    /**
     * 仅缺省时采用领域默认值，显式 null 不能替代整数。
     * @throws BusinessException 显式空值、非整数或超出 int 范围
     */
    public int integer(String key, int fallback) {
        if (!node.has(key)) {
            return fallback;
        }
        Integer value = integer(key);
        if (value == null) {
            throw new BusinessException(key + " 不能为 null");
        }
        return value;
    }

    /** 仅省略字段时采用默认文本，显式空值和空白按必填字段拒绝。 */
    public String textOrDefault(String key, String fallback) {
        return node.has(key) ? required(key) : fallback;
    }

    /** 仅接收 JSON 布尔值，拒绝字符串真值。 */
    public boolean flag(String key, boolean fallback) {
        if (!node.has(key))
            return fallback;
        if (!node.path(key).isBoolean())
            throw new BusinessException(key + " 必须是布尔值");
        return node.path(key).asBoolean();
    }

    /** 只允许枚举名，避免序号映射导致访问级别变化。 */
    public <T extends Enum<T>> T choice(String key, Class<T> type) {
        try {
            return Enum.valueOf(type, required(key));
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException(key + " 枚举值不受支持");
        }
    }

    private List<JsonNode> array(String key) {
        JsonNode array = node.path(key);
        if (array.isMissingNode())
            return List.of();
        if (!array.isArray())
            throw new BusinessException(key + " 必须是数组");
        return List.copyOf(array.values());
    }

    private static String string(JsonNode value, String key) {
        if (!value.isString() || value.asString().indexOf(0) >= 0)
            throw new BusinessException(key + " 必须是不含空字符的文本");
        return value.asString();
    }
}
