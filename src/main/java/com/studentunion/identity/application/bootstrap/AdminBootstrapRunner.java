package com.studentunion.identity.application.bootstrap;

import java.time.Clock;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.studentunion.identity.domain.account.PasswordPolicy;
import com.studentunion.identity.domain.account.UserAccount;
import com.studentunion.identity.domain.account.UserAccountRepository;
import com.studentunion.identity.domain.account.UserCredential;
import com.studentunion.identity.domain.account.UserCredentialRepository;
import com.studentunion.identity.infrastructure.admin.AccountGovernanceStore;
import com.studentunion.shared.domain.ActorRole;

/** 多实例启动时串行确认全站管理员角色。凭据只在首次建号事务使用。 */
@Component
@Profile("!test")
@ConditionalOnProperty(prefix = "app.identity.bootstrap-admin", name = "enabled", havingValue = "true")
class AdminBootstrapRunner implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapRunner.class);

    private final AdminBootstrapProperties properties;
    private final AccountGovernanceStore store;
    private final UserAccountRepository accounts;
    private final UserCredentialRepository credentials;
    private final PasswordEncoder passwords;
    private final TransactionTemplate transactions;
    private final Clock clock;

    AdminBootstrapRunner(AdminBootstrapProperties properties, AccountGovernanceStore store, UserAccountRepository accounts,
            UserCredentialRepository credentials, PasswordEncoder passwords, PlatformTransactionManager transactionManager, Clock clock) {
        this.properties = properties;
        this.store = store;
        this.accounts = accounts;
        this.credentials = credentials;
        this.passwords = passwords;
        // 等待治理锁的 SELECT 可能先于另一实例提交；随后检查管理员时必须取得新的语句快照。
        this.transactions = new TransactionTemplate(transactionManager);
        this.transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.clock = clock;
    }

    /** 显式启用但缺少有效输入时使部署失败，提交成功后仅记录创建事实。 */
    @Override
    public void run(ApplicationArguments args) {
        String username = properties.username();
        String password = properties.password();
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            throw new IllegalStateException("管理员引导已启用，须配置用户名和密码");
        }
        PasswordPolicy.requireStrong(password);
        Boolean created = transactions.execute(status -> createIfAbsent(username, password));
        if (Boolean.TRUE.equals(created)) {
            log.info("首次部署的管理员账号已创建");
        }
    }

    /** 治理锁覆盖检查、账号及凭据写入，停用管理员和同名普通账号都不能被接管。 */
    private boolean createIfAbsent(String username, String password) {
        store.lockAdministratorGovernance();
        if (store.hasAdministrator()) {
            return false;
        }
        UserAccount account = UserAccount.register(username);
        account.replaceRoles(Set.of(ActorRole.MEMBER, ActorRole.ADMIN));
        accounts.save(account);
        credentials.save(new UserCredential(account.id(), passwords.encode(password), clock.instant()));
        return true;
    }
}
