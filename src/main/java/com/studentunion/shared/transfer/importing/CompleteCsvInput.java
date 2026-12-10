package com.studentunion.shared.transfer.importing;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

import com.studentunion.shared.error.BusinessException;

/** Fesod 2.1 会吞掉引号内的提前 EOF。读取同一字节流时校验这个边界，避免前缀被误报为整份成功。 */
final class CompleteCsvInput extends FilterInputStream {
    private boolean fieldStart = true;
    private boolean quoted;
    private boolean afterQuote;

    CompleteCsvInput(InputStream input) { super(input); }

    @Override
    public int read() throws IOException {
        int value = in.read();
        if (value < 0)
            end();
        else
            inspect(value);
        return value;
    }

    @Override
    public int read(byte[] bytes, int offset, int length) throws IOException {
        int count = in.read(bytes, offset, length);
        if (count < 0)
            end();
        else
            for (int i = offset; i < offset + count; i++)
                inspect(bytes[i]);
        return count;
    }

    private void inspect(int value) {
        if (value == '"' && (fieldStart || quoted || afterQuote)) {
            quoted = !quoted;
            afterQuote = !quoted;
            fieldStart = false;
        } else if (!quoted) {
            fieldStart = value == ',' || value == '\n' || value == '\r';
            afterQuote = false;
        }
    }

    private void end() {
        if (quoted)
            throw new BusinessException("CSV 引号字段在文件末尾未闭合");
    }
}
