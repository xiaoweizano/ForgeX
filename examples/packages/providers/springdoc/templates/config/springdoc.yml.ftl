springdoc:
  swagger-ui:
    path: /${config.uiPath}
    operations-sorter: <#if config.sortAlphabetically>alpha<#else>none</#if>
    tags-sorter: <#if config.sortAlphabetically>alpha<#else>none</#if>
  api-docs:
    path: /api-docs
