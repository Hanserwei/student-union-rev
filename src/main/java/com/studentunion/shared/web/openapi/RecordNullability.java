package com.studentunion.shared.web.openapi;

import java.beans.Introspector;
import java.lang.reflect.AnnotatedType;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import org.jspecify.annotations.Nullable;
import org.springframework.web.method.HandlerMethod;

/** Swagger 未从 record 的 TYPE_USE 注解推导空值。按控制器签名遍历实际暴露的 DTO。 */
final class RecordNullability {
    private final OpenAPI api;
    private final Set<Class<?>> visited = new HashSet<>();

    private RecordNullability(OpenAPI api) {
        this.api = api;
    }

    static void apply(OpenAPI api, Collection<HandlerMethod> handlers) {
        var records = new RecordNullability(api);
        for (HandlerMethod handler : handlers) {
            if (handler.getBeanType().getPackageName().startsWith("com.studentunion.")) {
                records.visit(handler.getMethod().getGenericReturnType());
                for (Type type : handler.getMethod().getGenericParameterTypes()) {
                    records.visit(type);
                }
            }
        }
    }

    private void visit(Type type) {
        if (type instanceof ParameterizedType container) {
            for (Type argument : container.getActualTypeArguments()) {
                visit(argument);
            }
            visit(container.getRawType());
        } else if (type instanceof Class<?> dto && dto.isRecord() && visited.add(dto)) {
            documentRecord(dto);
        }
    }

    private void documentRecord(Class<?> dto) {
        Schema<?> schema = api.getComponents().getSchemas().get(dto.getSimpleName());
        for (RecordComponent field : dto.getRecordComponents()) {
            documentProperty(schema, field.getName(), field.getAnnotatedType());
            visit(field.getGenericType());
        }
        // 表单字典等派生字段通过 getter 返回关联 DTO，也须递归解析其字段约束。
        for (Method method : dto.getDeclaredMethods()) {
            String name = method.getName();
            if (method.getParameterCount() == 0 && name.startsWith("get") && name.length() > 3) {
                documentProperty(schema, Introspector.decapitalize(name.substring(3)), method.getAnnotatedReturnType());
                visit(method.getGenericReturnType());
            }
        }
    }

    private static void documentProperty(@Nullable Schema<?> model, String name, AnnotatedType type) {
        if (model == null || model.getProperties() == null) return;
        Schema<?> field = model.getProperties().get(name);
        if (field == null) return;
        if (type.getType() instanceof Class<?> raw && raw.isPrimitive()) {
            // Jackson 3 对 record 的原始类型拒绝缺值，生成的请求类型应表达这一要求。
            model.addRequiredItem(name);
        } else if (type.isAnnotationPresent(Nullable.class)) {
            // 独立的 anyOf 包装不会放宽共享引用的类型或其原有字段约束。
            model.addProperty(name, new Schema<>().addAnyOfItem(field).addAnyOfItem(new Schema<>().types(Set.of("null"))));
        }
    }
}
