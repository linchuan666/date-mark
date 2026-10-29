# Presidio —— 数据保护与去标识化 SDK

> :mega: Presidio 已迁移到新地址！[点此了解迁移说明](docs/project_transition.md) :mega:

**面向文本与图像、上下文感知、可插拔、可定制的 PII（个人身份信息）去标识化服务。**

---

## 什么是 Presidio

Presidio（源自拉丁语 *praesidium*，意为“防护、守卫”）用来帮助组织妥善管理和治理敏感数据。它为文本中的隐私实体——例如信用卡号、姓名、位置、社保号、比特币钱包、美国电话号码、金融数据等——提供快速的 **识别（identification）** 与 **匿名化（anonymization）** 模块。

> 直观理解：Presidio 分两段——先用「识别器」找出敏感信息，再用「匿名化器」把找到的敏感信息打码/替换/脱敏。这正好对应你们 DataMask 的「敏感数据发现 → 脱敏」两条线。

### 相关链接

- :blue_book: [完整文档](https://data-privacy-stack.github.io/presidio)
- :mega: [项目迁移说明](docs/project_transition.md)
- :question: [常见问题 FAQ](docs/faq.md)
- :thought_balloon: [在线演示 Demo](https://huggingface.co/spaces/presidio/presidio_demo)
- :flight_departure: [示例 Examples](https://data-privacy-stack.github.io/presidio/samples/)

## 目标（Goals）

- 让组织能更简单地保护隐私：把去标识化技术“民主化”，并让决策过程透明化。
- 支持针对特定业务需求进行扩展与定制。
- 在多个平台上支持全自动与半自动的 PII 去标识化流程。

## 主要特性（Main features）

1. **内置或自定义的 PII 识别器**：结合命名实体识别（NER）、正则表达式、规则逻辑与校验和，支持多语言上下文。
2. 支持接入**外部的 PII 检测模型**。
3. **多种使用方式**：从 Python / PySpark 工作负载，到 Docker、Kubernetes。
4. PII 识别与去标识化**高度可定制**。
5. 提供**图像中 PII 文本打码**模块（支持标准图片类型与 DICOM 医学影像）。

> :warning: Presidio 能帮助识别非结构化/结构化文本中的敏感/PII 数据。但由于它依赖自动化检测机制，**无法保证发现所有敏感信息**，因此仍需配合其它系统与保护措施。

## 安装 Presidio

1. [使用 pip 安装](https://data-privacy-stack.github.io/presidio/installation/#using-pip)
2. [使用 Docker 安装](https://data-privacy-stack.github.io/presidio/installation/#using-docker)
3. [从源码安装](https://data-privacy-stack.github.io/presidio/installation/#install-from-source)
4. [从 V1 迁移到 V2](./docs/presidio_V2.md)

## 运行 Presidio

1. [快速开始](https://data-privacy-stack.github.io/presidio/getting_started)
2. [搭建开发环境](https://data-privacy-stack.github.io/presidio/development)
3. [文本 PII 去标识化](https://data-privacy-stack.github.io/presidio/text_anonymization)
4. [图像 PII 去标识化](https://data-privacy-stack.github.io/presidio/image-redactor)
5. [使用示例与部署示例](https://data-privacy-stack.github.io/presidio/samples)

---

## 支持（Support）

- 提 issue 前请先看[文档](https://data-privacy-stack.github.io/presidio/)。
- 一般讨论请用 [GitHub 讨论区](https://github.com/data-privacy-stack/presidio/discussions)。
- 使用问题、bug、改进建议，请提 [GitHub issue](https://github.com/data-privacy-stack/presidio/issues)。
- 其它事宜请邮件联系 [presidio@dataprivacystack.org](mailto:presidio@dataprivacystack.org)。

## 贡献（Contributing）

贡献方式见 [贡献指南](CONTRIBUTING.md)。本项目遵循 [Contributor Covenant 行为准则](CODE_OF_CONDUCT.md)。

---

> 附：原仓库 `github.com/microsoft/presidio`，现已迁到 `github.com/data-privacy-stack/presidio`。
