package com.studentunion.shared.transfer;

import java.util.List;

/**
 * 单条输入在文件中的位置与文本值。编号从一开始，包括首行表头。
 * @param sheet 工作表序号，CSV 固定为 1
 * @param number 工作表内原始行号，CSV 使用包含引号换行的逻辑记录序号
 * @param cells 与表头对应的输入文本，空单元格用空字符串表示
 */
public record ImportRow(int sheet, int number, List<String> cells) {}
