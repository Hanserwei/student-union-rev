package com.studentunion.content.domain;

import java.util.ArrayDeque;
import java.util.Objects;

import org.commonmark.node.HtmlBlock;
import org.commonmark.node.HtmlInline;
import org.commonmark.node.Image;
import org.commonmark.node.Link;
import org.commonmark.node.LinkReferenceDefinition;
import org.commonmark.node.Node;
import org.commonmark.parser.Parser;
import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ExternalUrl;

/** 编辑资料的输入契约。正文采用无扩展的 CommonMark，所有导航和媒体地址共享 HTTPS 校验。 */
public final class EditorialText {
    private static final Parser MARKDOWN = Parser.builder().build();

    private EditorialText() {
    }

    /** 必填文案须具备可显示字符，否则拒绝保存。 */
    public static String required(String text) {
        if (Objects.requireNonNull(text, "缺少文案").isBlank()) {
            throw new IllegalArgumentException("文案不能为空白");
        }
        return text;
    }

    /**
     * 保留原始 Markdown 排版，按语法节点检查链接、自动链接、图片及引用定义的真实目标。
     * 文本中的比较符、括号与代码示例保持普通文本语义。
     * @throws IllegalArgumentException 正文为空白、含原生 HTML，或导航目标违反 HTTPS 规则
     */
    public static String body(String text) {
        ArrayDeque<Node> pending = new ArrayDeque<>();
        pending.push(MARKDOWN.parse(required(text)));
        while (!pending.isEmpty()) {
            Node node = pending.pop();
            switch (node) {
                case Link link -> new ExternalUrl(link.getDestination());
                case Image image -> new ExternalUrl(image.getDestination());
                case LinkReferenceDefinition reference -> new ExternalUrl(reference.getDestination());
                case HtmlInline _, HtmlBlock _ -> throw new IllegalArgumentException("正文不能包含原生 HTML");
                default -> { /* 普通排版节点不持有可执行的导航目标。 */ }
            }
            for (@Nullable Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                pending.push(child);
            }
        }
        return text;
    }

    /** 可选的封面、缩略图、头像地址采用与外链相同的 HTTPS 约束。 */
    public static @Nullable String optionalUrl(@Nullable String url) {
        return url == null ? null : new ExternalUrl(url).value();
    }

    /** 排序值从零计数，负数无法作为有效的展示优先级。 */
    public static int order(int order) {
        if (order < 0) {
            throw new IllegalArgumentException("排序值必须非负");
        }
        return order;
    }
}
