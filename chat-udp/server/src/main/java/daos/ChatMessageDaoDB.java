package daos;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import DBConfig.ConnectionManager;
import model.ChatMessage;

public class ChatMessageDaoDB implements Dao<ChatMessage, Long>{

    private static final String URL  = (System.getenv("DB_URL")  != null) ? System.getenv("DB_URL")  : "jdbc:postgresql://127.0.0.1:5432/icesi_chat";
    private static final String USER = (System.getenv("DB_USER") != null) ? System.getenv("DB_USER") : "chatuser";
    private static final String PASS = (System.getenv("DB_PASS") != null) ? System.getenv("DB_PASS") : "NuevaClaveSegura123";

    @Override
    public List<ChatMessage> findAll() {
        try {
            List<ChatMessage> list = new ArrayList<>();
            Connection conn = ConnectionManager.getInstance(URL, USER, PASS).getConnection();
            String sql = "SELECT id, chat_id, type, from_user, ts, content FROM chat_messages ORDER BY id";
            Statement st = conn.createStatement();
            ResultSet rs = st.executeQuery(sql);
            while (rs.next()) list.add(fromRS(rs));
            conn.close();
            return list;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public ChatMessage finById(Long id) {
        try {
            Connection conn = ConnectionManager.getInstance(URL, USER, PASS).getConnection();
            String sql = "SELECT id, chat_id, type, from_user, ts, content FROM chat_messages WHERE id=?";
            PreparedStatement ps = conn.prepareStatement(sql);
            ps.setLong(1, id);
            ResultSet rs = ps.executeQuery();
            ChatMessage m = null;
            if (rs.next()) m = fromRS(rs);
            conn.close();
            return m;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public ChatMessage update(ChatMessage entity) {
        try {
            Connection conn = ConnectionManager.getInstance(URL, USER, PASS).getConnection();
            String sql = "UPDATE chat_messages SET chat_id=?, type=?, from_user=?, ts=?, content=? WHERE id=?";
            PreparedStatement ps = conn.prepareStatement(sql);
            ps.setString(1, entity.getChatId());
            ps.setString(2, entity.getType());
            ps.setString(3, entity.getFromUser());
            ps.setLong(4, entity.getTs());
            ps.setString(5, entity.getContent());
            ps.setLong(6, entity.getId());
            ps.executeUpdate();
            conn.close();
            return entity;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void delete(ChatMessage entity) {
        try {
            Connection conn = ConnectionManager.getInstance(URL, USER, PASS).getConnection();
            String sql = "DELETE FROM chat_messages WHERE id=?";
            PreparedStatement ps = conn.prepareStatement(sql);
            ps.setLong(1, entity.getId());
            ps.executeUpdate();
            conn.close();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void save(ChatMessage entity) {
        try {
            Connection conn = ConnectionManager.getInstance(URL, USER, PASS).getConnection();
            String sql = "INSERT INTO chat_messages(chat_id, type, from_user, ts, content) VALUES (?,?,?,?,?) RETURNING id";
            PreparedStatement ps = conn.prepareStatement(sql);
            ps.setString(1, entity.getChatId());
            ps.setString(2, entity.getType());
            ps.setString(3, entity.getFromUser());
            ps.setLong(4, entity.getTs());
            ps.setString(5, entity.getContent());
            ResultSet rs = ps.executeQuery();
            if (rs.next()) entity.setId(rs.getLong(1));
            conn.close();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    // ===== Nuevas consultas =====

    public List<ChatMessage> findByChat(String chatId, int limit) {
        try {
            List<ChatMessage> list = new ArrayList<>();
            Connection conn = ConnectionManager.getInstance(URL, USER, PASS).getConnection();
            String sql = "SELECT id, chat_id, type, from_user, ts, content " +
                         "FROM chat_messages WHERE chat_id=? " +
                         "ORDER BY id DESC LIMIT ?";
            PreparedStatement ps = conn.prepareStatement(sql);
            ps.setString(1, chatId);
            ps.setInt(2, Math.max(1, limit));
            ResultSet rs = ps.executeQuery();
            while (rs.next()) list.add(fromRS(rs));
            conn.close();
            // invertimos para devolver de antiguo -> reciente
            list.sort((a,b) -> Long.compare(a.getId(), b.getId()));
            return list;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public ChatMessage lastVoice(String chatId) {
        try {
            Connection conn = ConnectionManager.getInstance(URL, USER, PASS).getConnection();
            String sql = "SELECT id, chat_id, type, from_user, ts, content " +
                         "FROM chat_messages WHERE chat_id=? AND type='voice_note' " +
                         "ORDER BY id DESC LIMIT 1";
            PreparedStatement ps = conn.prepareStatement(sql);
            ps.setString(1, chatId);
            ResultSet rs = ps.executeQuery();
            ChatMessage m = null;
            if (rs.next()) m = fromRS(rs);
            conn.close();
            return m;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private ChatMessage fromRS(ResultSet rs) throws Exception {
        ChatMessage m = new ChatMessage();
        m.setId(rs.getLong("id"));
        m.setChatId(rs.getString("chat_id"));
        m.setType(rs.getString("type"));
        m.setFromUser(rs.getString("from_user"));
        m.setTs(rs.getLong("ts"));
        m.setContent(rs.getString("content"));
        return m;
    }
}