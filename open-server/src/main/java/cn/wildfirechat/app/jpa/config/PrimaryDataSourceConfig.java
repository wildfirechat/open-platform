package cn.wildfirechat.app.jpa.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateProperties;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateSettings;
import org.springframework.boot.autoconfigure.orm.jpa.JpaProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.orm.jpa.EntityManagerFactoryBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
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
 * 主数据源：开放平台自身的库（t_application / t_user / t_user_application / t_application_company 等）。
 *
 * <p>为什么需要显式声明：本服务新增了「组织架构服务库」作为第二个数据源，而 Spring Boot 的
 * {@code DataSourceAutoConfiguration} 只要发现容器里已经存在 DataSource Bean，就会整体退让，
 * 主数据源就不会再被自动创建。因此这里把主数据源、EntityManagerFactory、事务管理器都显式声明出来，
 * 并用 {@link Primary} 标记，保证原有 JPA 仓储、事务、data.sql 初始化行为不变。</p>
 *
 * <p>关键兼容点：显式创建 EntityManagerFactory 时，Spring Boot 自动配置里那套「驼峰转下划线」的
 * Hibernate 命名策略不会自动生效（会让 {@code createDt} 映射成 {@code createdt} 而不是既有的
 * {@code create_dt}，导致已有数据库对不上）。因此这里复用 {@link HibernateProperties} +
 * {@link JpaProperties} 推导 Hibernate 属性，保持与升级前自动配置完全一致。</p>
 *
 * <p>配置格式保持兼容：仍然使用 {@code spring.datasource.url / username / password / driver-class-name}
 * （通过 {@link DataSourceProperties} 绑定），连接池参数继续使用 {@code spring.datasource.hikari.*}。</p>
 */
@Configuration
@EnableTransactionManagement
@EnableJpaRepositories(
        basePackages = "cn.wildfirechat.app.jpa",
        entityManagerFactoryRef = "primaryEntityManagerFactory",
        transactionManagerRef = "primaryTransactionManager")
public class PrimaryDataSourceConfig {

    /**
     * 绑定 spring.datasource.*（url/username/password/driver-class-name），
     * 与升级前 Spring Boot 自动配置使用的 DataSourceProperties 完全一致。
     */
    @Primary
    @Bean(name = "primaryDataSourceProperties")
    @ConfigurationProperties(prefix = "spring.datasource")
    public DataSourceProperties primaryDataSourceProperties() {
        return new DataSourceProperties();
    }

    @Primary
    @Bean(name = "primaryDataSource")
    @ConfigurationProperties(prefix = "spring.datasource.hikari")
    public DataSource primaryDataSource(
            @Qualifier("primaryDataSourceProperties") DataSourceProperties primaryDataSourceProperties) {
        return primaryDataSourceProperties.initializeDataSourceBuilder().build();
    }

    @Autowired
    private JpaProperties jpaProperties;

    @Autowired
    private HibernateProperties hibernateProperties;

    @Value("${spring.jpa.hibernate.ddl-auto:update}")
    private String ddlAuto;

    /**
     * 复用 Spring Boot 自动配置的 Hibernate 属性推导，保证命名策略、spring.jpa.properties.*、
     * ID 生成策略、DDL 等与升级前完全一致。
     */
    private Map<String, Object> buildHibernateProperties() {
        Map<String, Object> properties = new HashMap<>(hibernateProperties.determineHibernateProperties(
                jpaProperties.getProperties(), new HibernateSettings().ddlAuto(() -> ddlAuto)));
        properties.put("hibernate.hbm2ddl.auto", ddlAuto);
        return properties;
    }

    @Primary
    @Bean(name = "primaryEntityManagerFactory")
    public LocalContainerEntityManagerFactoryBean primaryEntityManagerFactory(
            EntityManagerFactoryBuilder builder,
            @Qualifier("primaryDataSource") DataSource primaryDataSource) {
        return builder
                .dataSource(primaryDataSource)
                .packages("cn.wildfirechat.app.jpa")
                .persistenceUnit("primary")
                .properties(buildHibernateProperties())
                .build();
    }

    @Primary
    @Bean(name = "primaryTransactionManager")
    public PlatformTransactionManager primaryTransactionManager(
            @Qualifier("primaryEntityManagerFactory") EntityManagerFactory primaryEntityManagerFactory) {
        return new JpaTransactionManager(primaryEntityManagerFactory);
    }
}
