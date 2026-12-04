package cn.wildfirechat.app.jpa.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateProperties;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateSettings;
import org.springframework.boot.autoconfigure.orm.jpa.JpaProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.boot.orm.jpa.EntityManagerFactoryBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.persistence.EntityManagerFactory;
import javax.sql.DataSource;
import java.util.HashMap;
import java.util.Map;

/**
 * 第二个数据源：组织架构服务（organization-platform）的库，只读。
 *
 * <p>多公司支持需要知道「有哪些公司」以及「当前登录用户属于哪些公司」，这些数据都在
 * 组织架构服务的库里（{@code t_organization} / {@code t_employment}）。本服务直接以只读方式
 * 连接该库，读取时不经过 HTTP，避免两个服务之间强耦合。</p>
 *
 * <p>该数据源是可选依赖：只有配置了 {@code spring.org-datasource.hikari.jdbc-url} 才会创建。
 * 未配置时本服务照常启动，只是「按公司区分应用」的能力关闭，所有应用对所有用户可见，
 * 与升级前行为一致。</p>
 *
 * <p>只读保证：{@code hibernate.hbm2ddl.auto} 固定为 {@code none}，且连接池建议配置
 * {@code spring.org-datasource.hikari.read-only=true}，绝不允许 Hibernate 修改组织架构服务的表结构。</p>
 *
 * <p>注意：实体包 {@code cn.wildfirechat.app.org.jpa} 不在主数据源
 * {@link PrimaryDataSourceConfig} 的扫描范围（{@code cn.wildfirechat.app.jpa}）内，
 * 因此不会被主数据源误扫。</p>
 */
@Configuration
@EnableTransactionManagement
@EnableJpaRepositories(
        basePackages = "cn.wildfirechat.app.org.jpa",
        entityManagerFactoryRef = "orgEntityManagerFactory",
        transactionManagerRef = "orgTransactionManager")
@ConditionalOnProperty(prefix = "spring.org-datasource.hikari", name = "jdbc-url", matchIfMissing = false)
public class OrgDataSourceConfig {

    @Bean(name = "orgDataSource")
    @ConfigurationProperties(prefix = "spring.org-datasource.hikari")
    public DataSource orgDataSource() {
        return DataSourceBuilder.create().build();
    }

    @Autowired
    private JpaProperties jpaProperties;

    @Autowired
    private HibernateProperties hibernateProperties;

    @Bean(name = "orgEntityManagerFactory")
    public LocalContainerEntityManagerFactoryBean orgEntityManagerFactory(
            EntityManagerFactoryBuilder builder,
            @Qualifier("orgDataSource") DataSource orgDataSource) {
        // 复用 Spring Boot 的 Hibernate 属性推导（命名策略、spring.jpa.properties.* 等）
        Map<String, Object> properties = new HashMap<>(hibernateProperties.determineHibernateProperties(
                jpaProperties.getProperties(), new HibernateSettings()));
        // 只读：绝不能让 Hibernate 去改组织架构服务的表结构
        properties.put("hibernate.hbm2ddl.auto", "none");
        return builder
                .dataSource(orgDataSource)
                .packages("cn.wildfirechat.app.org.jpa")
                .persistenceUnit("org")
                .properties(properties)
                .build();
    }

    @Bean(name = "orgTransactionManager")
    public PlatformTransactionManager orgTransactionManager(
            @Qualifier("orgEntityManagerFactory") EntityManagerFactory orgEntityManagerFactory) {
        return new JpaTransactionManager(orgEntityManagerFactory);
    }
}
