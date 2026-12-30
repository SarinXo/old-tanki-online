/*
 * Decompiled with CFR 0.153-SNAPSHOT (d6f6758-dirty).
 */
package gtanks.main.database.impl;

import gtanks.logger.Logger;
import gtanks.logger.Type;
import gtanks.logger.remote.LogObject;
import gtanks.logger.remote.RemoteDatabaseLogger;
import gtanks.main.database.DatabaseManager;
import gtanks.main.netty.blackip.BlackIP;
import gtanks.services.hibernate.HibernateService;
import gtanks.users.TypeUser;
import gtanks.users.User;
import gtanks.users.garage.Garage;
import gtanks.users.karma.Karma;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentSkipListMap;
import javax.persistence.TypedQuery;
import javax.persistence.criteria.CriteriaBuilder;
import javax.persistence.criteria.CriteriaQuery;
import javax.persistence.criteria.Root;
import org.hibernate.Session;
import org.hibernate.Transaction;
import org.hibernate.query.NativeQuery;
import org.hibernate.query.Query;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;

public class DatabaseManagerImpl
extends Thread
implements DatabaseManager {
    private static final DatabaseManagerImpl instance = new DatabaseManagerImpl();
    private final Map<String, User> cache = new ConcurrentSkipListMap<String, User>(String.CASE_INSENSITIVE_ORDER);

    private DatabaseManagerImpl() {
        super("DatabaseManagerImpl THREAD");
    }

    private static void rollback(Transaction tx) {
        if (tx != null) {
            try {
                if (tx.isActive()) {
                    tx.rollback();
                }
            } catch (Exception ignored) {
            }
        }
    }

    private static void closeQuietly(Session session) {
        if (session != null) {
            try {
                session.close();
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void register(User user) {
        this.configurateNewAccount(user);
        Garage garage = new Garage();
        garage.parseJSONData();
        garage.setUserId(user.getNickname());
        Karma emptyKarma = new Karma();
        emptyKarma.setUserId(user.getNickname());
        Session session = null;
        Transaction tx = null;
        try {
            session = HibernateService.getSessionFactory().openSession();
            tx = session.beginTransaction();
            this.removeOrphanAccountData(session, user.getNickname());
            session.save(user);
            session.save(garage);
            session.save(emptyKarma);
            tx.commit();
        } catch (Exception e) {
            DatabaseManagerImpl.rollback(tx);
            e.printStackTrace();
            RemoteDatabaseLogger.error(e);
        } finally {
            DatabaseManagerImpl.closeQuietly(session);
        }
    }

    private void removeOrphanAccountData(Session session, String nickname) {
        Query deleteGarage = session.createQuery("DELETE FROM Garage G WHERE G.userId = :nickname");
        deleteGarage.setParameter("nickname", (Object)nickname);
        deleteGarage.executeUpdate();
        Query deleteKarma = session.createQuery("DELETE FROM Karma K WHERE K.userId = :nickname");
        deleteKarma.setParameter("nickname", (Object)nickname);
        deleteKarma.executeUpdate();
    }

    @Override
    public String initHallOfFameData() {
        List<User> usersFromDatabase = this.getAllUsersOrderedByRating();
        String jsonString = null;
        if (usersFromDatabase != null && !usersFromDatabase.isEmpty()) {
            Collections.sort(usersFromDatabase, Comparator.comparing(User::getRating).reversed());
            JSONArray usersArray = new JSONArray();
            for (User user : usersFromDatabase) {
                JSONObject userData = new JSONObject();
                userData.put("userName", user.getNickname());
                JSONArray awardsArray = new JSONArray();
                awardsArray.add("GTANKS BETA TESTER");
                userData.put("awards", awardsArray);
                userData.put("rank", user.getRang() + 1);
                userData.put("userRating", user.getRating());
                usersArray.add(userData);
            }
            JSONObject jsonData = new JSONObject();
            jsonData.put("users", usersArray);
            jsonString = jsonData.toJSONString();
        }
        return jsonString;
    }

    private List<User> getAllUsersOrderedByRating() {
        List<User> usersFromDatabase = null;
        Session session = null;
        Transaction tx = null;
        try {
            session = HibernateService.getSessionFactory().openSession();
            tx = session.beginTransaction();
            CriteriaBuilder criteriaBuilder = session.getCriteriaBuilder();
            CriteriaQuery<User> criteriaQuery = criteriaBuilder.createQuery(User.class);
            Root<User> root = criteriaQuery.from(User.class);
            criteriaQuery.select(root).orderBy(criteriaBuilder.desc(root.get("rating")));
            usersFromDatabase = session.createQuery(criteriaQuery).getResultList();
            tx.commit();
        } catch (Exception e) {
            DatabaseManagerImpl.rollback(tx);
            e.printStackTrace();
            RemoteDatabaseLogger.error(e);
        } finally {
            DatabaseManagerImpl.closeQuietly(session);
        }
        return usersFromDatabase;
    }

    @Override
    public void update(Karma karma) {
        Session session = null;
        Transaction tx = null;
        User user = this.cache.get(karma.getUserId());
        if (user != null) {
            user.setKarma(karma);
        }
        try {
            session = HibernateService.getSessionFactory().openSession();
            tx = session.beginTransaction();
            session.update(karma);
            tx.commit();
        } catch (Exception e) {
            DatabaseManagerImpl.rollback(tx);
            e.printStackTrace();
            RemoteDatabaseLogger.error(e);
        } finally {
            DatabaseManagerImpl.closeQuietly(session);
        }
    }

    @Override
    public void update(Garage garage) {
        Session session = null;
        Transaction tx = null;
        try {
            session = HibernateService.getSessionFactory().openSession();
            tx = session.beginTransaction();
            session.update(garage);
            tx.commit();
        } catch (Exception e) {
            DatabaseManagerImpl.rollback(tx);
            e.printStackTrace();
            RemoteDatabaseLogger.error(e);
        } finally {
            DatabaseManagerImpl.closeQuietly(session);
        }
    }

    @Override
    public void update(User user) {
        Session session = null;
        Transaction tx = null;
        try {
            session = HibernateService.getSessionFactory().openSession();
            tx = session.beginTransaction();
            session.update(user);
            tx.commit();
        } catch (Exception e) {
            DatabaseManagerImpl.rollback(tx);
            e.printStackTrace();
            RemoteDatabaseLogger.error(e);
        } finally {
            DatabaseManagerImpl.closeQuietly(session);
        }
    }

    @Override
    public User getUserById(String nickname) {
        User user = this.getUserByIdFromCache(nickname);
        if (user != null) {
            return user;
        }
        Session session = null;
        Transaction tx = null;
        try {
            session = HibernateService.getSessionFactory().openSession();
            tx = session.beginTransaction();
            Query query = session.createQuery("FROM User U WHERE U.nickname = :nickname");
            query.setString("nickname", nickname);
            user = (User)query.uniqueResult();
            tx.commit();
        } catch (Exception e) {
            DatabaseManagerImpl.rollback(tx);
            e.printStackTrace();
            RemoteDatabaseLogger.error(e);
        } finally {
            DatabaseManagerImpl.closeQuietly(session);
        }
        return user;
    }

    public static DatabaseManager instance() {
        return instance;
    }

    @Override
    public void cache(User user) {
        if (user == null) {
            Logger.log(Type.ERROR, "DatabaseManagerImpl::cache user is null!");
            return;
        }
        this.cache.put(user.getNickname(), user);
    }

    @Override
    public void setPlace(User user) {
        Session session = null;
        Transaction tx = null;
        try {
            session = HibernateService.getSessionFactory().openSession();
            tx = session.beginTransaction();
            int userRating = user.getRating();
            TypedQuery<Long> query = session.createQuery("SELECT COUNT(*) FROM User U WHERE U.rating > :userRating", Long.class);
            query.setParameter("userRating", (Object)userRating);
            long userPlace = query.getSingleResult();
            user.setPlace((int)userPlace);
            tx.commit();
        } catch (Exception e) {
            DatabaseManagerImpl.rollback(tx);
            e.printStackTrace();
            RemoteDatabaseLogger.error(e);
        } finally {
            DatabaseManagerImpl.closeQuietly(session);
        }
    }

    @Override
    public List<String> getUsernamesWithSameIP(String ipAddress) {
        Session session = null;
        Transaction tx = null;
        try {
            session = HibernateService.getSessionFactory().openSession();
            tx = session.beginTransaction();
            String sql = "SELECT nickname FROM users WHERE SUBSTRING(last_ip, 1, LOCATE(':', last_ip || ':') - 1) = :ip";
            NativeQuery query = session.createSQLQuery(sql);
            query.setParameter("ip", (Object)ipAddress);
            List<String> usernames = query.list();
            tx.commit();
            return usernames;
        } catch (Exception e) {
            DatabaseManagerImpl.rollback(tx);
            RemoteDatabaseLogger.error("Error while fetching usernames with the same IP: " + e.getMessage());
            e.printStackTrace();
            return Collections.emptyList();
        } finally {
            DatabaseManagerImpl.closeQuietly(session);
        }
    }

    @Override
    public void uncache(String id) {
        this.cache.remove(id);
    }

    @Override
    public User getUserByIdFromCache(String nickname) {
        return this.cache.get(nickname);
    }

    @Override
    public boolean contains(String nickname) {
        return this.getUserById(nickname) != null;
    }

    public void configurateNewAccount(User user) {
        if (user.getCrystall() <= 0) {
            user.setCrystall(5);
        }
        if (user.getNextScore() <= 0 && user.getRang() == 0) {
            user.setNextScore(100);
        }
        if (user.getType() == null) {
            user.setType(TypeUser.DEFAULT);
        }
        user.setEmail(null);
        user.setFirstPurchase(true);
    }

    @Override
    public Garage getGarageByUser(User user) {
        Session session = null;
        Transaction tx = null;
        Garage garage = null;
        try {
            session = HibernateService.getSessionFactory().openSession();
            tx = session.beginTransaction();
            Query query = session.createQuery("FROM Garage G WHERE G.userId = :nickname");
            query.setString("nickname", user.getNickname());
            garage = (Garage)query.uniqueResult();
            tx.commit();
        } catch (Exception e) {
            DatabaseManagerImpl.rollback(tx);
            e.printStackTrace();
            RemoteDatabaseLogger.error(e);
        } finally {
            DatabaseManagerImpl.closeQuietly(session);
        }
        return garage;
    }

    @Override
    public Karma getKarmaByUser(User user) {
        if (user.getKarma() != null) {
            return user.getKarma();
        }
        Session session = null;
        Transaction tx = null;
        Karma karma = null;
        try {
            session = HibernateService.getSessionFactory().openSession();
            tx = session.beginTransaction();
            Query query = session.createQuery("FROM Karma K WHERE K.userId = :nickname");
            query.setString("nickname", user.getNickname());
            karma = (Karma)query.uniqueResult();
            tx.commit();
        } catch (Exception e) {
            DatabaseManagerImpl.rollback(tx);
            e.printStackTrace();
            RemoteDatabaseLogger.error(e);
        } finally {
            DatabaseManagerImpl.closeQuietly(session);
        }
        return karma;
    }

    @Override
    public BlackIP getBlackIPbyAddress(String address) {
        Session session = null;
        Transaction tx = null;
        List blackIPs = null;
        try {
            session = HibernateService.getSessionFactory().openSession();
            tx = session.beginTransaction();
            Query query = session.createQuery("FROM BlackIP B WHERE B.ip = :ip");
            query.setString("ip", address);
            blackIPs = query.list();
            tx.commit();
        } catch (Exception e) {
            DatabaseManagerImpl.rollback(tx);
            e.printStackTrace();
            RemoteDatabaseLogger.error(e);
        } finally {
            DatabaseManagerImpl.closeQuietly(session);
        }
        if (blackIPs != null && !blackIPs.isEmpty()) {
            return (BlackIP)blackIPs.get(0);
        }
        return null;
    }

    @Override
    public void register(BlackIP blackIP) {
        if (this.getBlackIPbyAddress(blackIP.getIp()) != null) {
            return;
        }
        Session session = null;
        Transaction tx = null;
        try {
            session = HibernateService.getSessionFactory().openSession();
            tx = session.beginTransaction();
            session.saveOrUpdate(blackIP);
            tx.commit();
        } catch (Exception e) {
            DatabaseManagerImpl.rollback(tx);
            e.printStackTrace();
            RemoteDatabaseLogger.error(e);
        } finally {
            DatabaseManagerImpl.closeQuietly(session);
        }
    }

    @Override
    public void unregister(BlackIP blackIP) {
        Session session = null;
        Transaction tx = null;
        try {
            session = HibernateService.getSessionFactory().openSession();
            tx = session.beginTransaction();
            Query query = session.createQuery("DELETE FROM BlackIP B WHERE B.ip = :ip");
            query.setParameter("ip", (Object)blackIP.getIp());
            query.executeUpdate();
            tx.commit();
        } catch (Exception e) {
            DatabaseManagerImpl.rollback(tx);
            e.printStackTrace();
            RemoteDatabaseLogger.error(e);
        } finally {
            DatabaseManagerImpl.closeQuietly(session);
        }
    }

    @Override
    public void register(LogObject log) {
        Session session = null;
        Transaction tx = null;
        try {
            session = HibernateService.getSessionFactory().openSession();
            tx = session.beginTransaction();
            session.save(log);
            tx.commit();
        } catch (Exception e) {
            DatabaseManagerImpl.rollback(tx);
            e.printStackTrace();
        } finally {
            DatabaseManagerImpl.closeQuietly(session);
        }
    }

    @Override
    public List<LogObject> collectLogs() {
        Session session = null;
        Transaction tx = null;
        try {
            session = HibernateService.getSessionFactory().openSession();
            tx = session.beginTransaction();
            List<LogObject> logs = session.createCriteria(LogObject.class).list();
            tx.commit();
            return logs;
        } catch (Exception e) {
            DatabaseManagerImpl.rollback(tx);
            e.printStackTrace();
            RemoteDatabaseLogger.error(e);
            return null;
        } finally {
            DatabaseManagerImpl.closeQuietly(session);
        }
    }
}
