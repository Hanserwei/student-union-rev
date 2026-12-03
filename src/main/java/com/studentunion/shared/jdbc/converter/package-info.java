/**
 * JDBC 与领域原语之间的独立读写转换器。
 * 读取时通过值对象构造器维护领域不变式，写入时保留底层值的持久化表示。
 */
@org.jspecify.annotations.NullMarked
package com.studentunion.shared.jdbc.converter;
