/**
 * 档案运营端口的包私有适配层。审核用例已依赖父包的档案工作区，单独隔离适配器可避免父包反向依赖审核包，
 * 同时限制适配器只能调用公开用例，不能直接调用工作区的包内修订入口。
 */
@org.jspecify.annotations.NullMarked
package com.studentunion.catalog.application.admin.listing.ops;
