package daos;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import DBConfig.ConnectionManager;
import model.ChatGroup;

public class ChatGroupDaoDB implements Dao<ChatGroup, Integer>{

    private static final String URL  = System.getenv().getOrDefault("DB_URL",  "jdbc:postgresql://127.0.0.1:5432/icesi_chat");
    private static final String USER = System.getenv().getOrDefault("DB_USER", "chatuser");
    private static final String PASS = System.getenv().getOrDefault("DB_PASS", "NuevaClaveSegura123");

    @Override
    public List<ChatGroup> findAll() {
        try {
            List<ChatGroup> groups = new ArrayList<>();
            Connection conn = ConnectionManager.getInstance(URL, USER, PASS).getConnection();
            String query = "SELECT id, name FROM chat_groups ORDER BY name";
            Statement statement = conn.createStatement();
            ResultSet rs = statement.executeQuery(query);
            while (rs.next()) {
                ChatGroup g = new ChatGroup();
                g.setId(rs.getInt("id"));
                g.setName(rs.getString("name"));
                groups.add(g);
            }
            conn.close();
            return groups;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public ChatGroup finById(Integer id) {
        try {
            Connection conn = ConnectionManager.getInstance(URL, USER, PASS).getConnection();
            String sql = "SELECT id, name FROM chat_groups WHERE id=?";
            PreparedStatement ps = conn.prepareStatement(sql);
            ps.setInt(1, id);
            ResultSet rs = ps.executeQuery();
            ChatGroup g = null;
            if (rs.next()) {
                g = new ChatGroup();
                g.setId(rs.getInt("id"));
                g.setName(rs.getString("name"));
            }
            conn.close();
            return g;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public Integer idByName(String name) {
        try {
            Connection conn = ConnectionManager.getInstance(URL, USER, PASS).getConnection();
            String sql = "SELECT id FROM chat_groups WHERE name=?";
            PreparedStatement ps = conn.prepareStatement(sql);
            ps.setString(1, name);
            ResultSet rs = ps.executeQuery();
            Integer id = null;
            if (rs.next()) id = rs.getInt(1);
            conn.close();
            return id;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public ChatGroup update(ChatGroup entity) {
        try {
            Connection conn = ConnectionManager.getInstance(URL, USER, PASS).getConnection();
            String sql = "UPDATE chat_groups SET name=? WHERE id=?";
            PreparedStatement ps = conn.prepareStatement(sql);
            ps.setString(1, entity.getName());
            ps.setInt(2, entity.getId());
            ps.executeUpdate();
            conn.close();
            return entity;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void delete(ChatGroup entity) {
        try {
            Connection conn = ConnectionManager.getInstance(URL, USER, PASS).getConnection();
            String sql = "DELETE FROM chat_groups WHERE id=?";
            PreparedStatement ps = conn.prepareStatement(sql);
            ps.setInt(1, entity.getId());
            ps.executeUpdate();
            conn.close();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void save(ChatGroup entity) {
        try {
            Connection conn = ConnectionManager.getInstance(URL, USER, PASS).getConnection();
            String sql = "INSERT INTO chat_groups(name) VALUES (?) RETURNING id";
            PreparedStatement ps = conn.prepareStatement(sql);
            ps.setString(1, entity.getName());
            ResultSet rs = ps.executeQuery();
            if (rs.next()) entity.setId(rs.getInt(1));
            conn.close();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public void addMember(int groupId, String username) {
        try {
            Connection conn = ConnectionManager.getInstance(URL, USER, PASS).getConnection();
            String sql = "INSERT INTO chat_group_members(group_id, username) VALUES (?,?) ON CONFLICT DO NOTHING";
            PreparedStatement ps = conn.prepareStatement(sql);
            ps.setInt(1, groupId);
            ps.setString(2, username);
            ps.executeUpdate();
            conn.close();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public Set<String> members(int groupId) {
        try {
            Set<String> set = new LinkedHashSet<>();
            Connection conn = ConnectionManager.getInstance(URL, USER, PASS).getConnection();
            String sql = "SELECT username FROM chat_group_members WHERE group_id=? ORDER BY username";
            PreparedStatement ps = conn.prepareStatement(sql);
            ps.setInt(1, groupId);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) set.add(rs.getString(1));
            conn.close();
            return set;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}