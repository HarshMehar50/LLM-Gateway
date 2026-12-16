package org.example.llmgateway.auth;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AccountRepository {

    private static final String KEY_COLUMNS = "id, team_id, user_id, name, key_prefix, created_at, revoked_at, "
            + "requests_per_minute, burst";

    private final JdbcClient jdbc;

    public AccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Team createTeam(String name) {
        return jdbc.sql("insert into team (name) values (?) returning *").param(name).query(Team.class).single();
    }

    public List<Team> findTeams() {
        return jdbc.sql("select * from team order by name").query(Team.class).list();
    }

    public boolean teamExists(long teamId) {
        return jdbc.sql("select exists (select from team where id = ?)").param(teamId).query(Boolean.class).single();
    }

    public User createUser(long teamId, String name) {
        return jdbc.sql("insert into app_user (team_id, name) values (?, ?) returning *")
                .params(teamId, name).query(User.class).single();
    }

    public List<User> findUsers(long teamId) {
        return jdbc.sql("select * from app_user where team_id = ? order by name")
                .param(teamId).query(User.class).list();
    }

    public boolean userExists(long teamId, long userId) {
        return jdbc.sql("select exists (select from app_user where team_id = ? and id = ?)")
                .params(teamId, userId).query(Boolean.class).single();
    }

    ApiKey createKey(long teamId, Long userId, String name, String prefix, String hash) {
        return jdbc.sql("""
                        insert into api_key (team_id, user_id, name, key_prefix, key_hash)
                        values (:teamId, :userId, :name, :prefix, :hash) returning\s""" + KEY_COLUMNS)
                .param("teamId", teamId).param("userId", userId).param("name", name)
                .param("prefix", prefix).param("hash", hash)
                .query(ApiKey.class).single();
    }

    public List<ApiKey> findKeys(long teamId) {
        return jdbc.sql("select " + KEY_COLUMNS + " from api_key where team_id = ? order by id")
                .param(teamId).query(ApiKey.class).list();
    }

    Optional<Caller> findCaller(String keyHash) {
        return jdbc.sql("""
                        select id as key_id, team_id, user_id, requests_per_minute, burst from api_key
                        where key_hash = ? and revoked_at is null""")
                .param(keyHash).query(Caller.class).optional();
    }

    /** Sets the key's rate limit; null means the gateway's default. Empty if there is no such key. */
    public Optional<ApiKey> updateLimit(long keyId, Integer requestsPerMinute, Integer burst) {
        return jdbc.sql("""
                        update api_key set requests_per_minute = :requestsPerMinute, burst = :burst
                        where id = :id returning\s""" + KEY_COLUMNS)
                .param("id", keyId).param("requestsPerMinute", requestsPerMinute).param("burst", burst)
                .query(ApiKey.class).optional();
    }

    /** Returns false if there is no such key. Revoking a key twice keeps the first date. */
    public boolean revokeKey(long keyId) {
        return jdbc.sql("update api_key set revoked_at = coalesce(revoked_at, now()) where id = ?")
                .param(keyId).update() == 1;
    }
}
