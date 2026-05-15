# AGENTS.md

## 协作规则

1. 使用 Java 17。
2. 使用 Spring Boot 3。
3. 所有接口统一返回 `Result`。
4. Controller 不写业务逻辑。
5. Service 负责业务编排。
6. Mapper 只负责数据库访问。
7. 不允许直接修改 Python Coding Agent 项目（`S:\coding_agent`）。
8. 每完成一个阶段都要更新 `README.md`。
9. 新增功能必须保留清晰注释和接口说明。

## 开发约定

- 保持模块边界清晰，优先在 `user` / `task` 模块内聚。
- 跨模块调用通过 service 接口完成，避免 controller 相互依赖。
- 公共能力放在 `common` 下维护。
- 所有异常通过全局异常处理统一转换。
