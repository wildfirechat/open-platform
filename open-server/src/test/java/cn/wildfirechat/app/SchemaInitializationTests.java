package cn.wildfirechat.app;

import cn.wildfirechat.app.jpa.User;
import cn.wildfirechat.app.jpa.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证显式声明 EntityManagerFactory 之后，data.sql 仍然在 Hibernate 建表之后执行
 * （依赖 application.properties 里的 spring.jpa.defer-datasource-initialization=true）。
 *
 * <p>用全新的 H2 内存库，避免本地 open_server 文件库里已有 admin 记录造成假阳性。
 * 这是「新增第二个数据源、把 JPA 配置从自动配置改为显式配置」后必须保住的行为：
 * 上线首次启动如果 data.sql 先于建表执行，管理后台的默认账号就不会被创建。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.datasource.url=jdbc:h2:mem:open_schema_init;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.sql.init.mode=always",
        "spring.sql.init.continue-on-error=true",
        "server.port=0"
})
public class SchemaInitializationTests {

    @Autowired
    private UserRepository userRepository;

    @Test
    public void dataSqlRunsAfterHibernateDdl() {
        Optional<User> admin = userRepository.findByAccount("admin");
        assertTrue(admin.isPresent(), "data.sql 应在 Hibernate 建表之后执行，并插入默认 admin 账户");
    }
}
