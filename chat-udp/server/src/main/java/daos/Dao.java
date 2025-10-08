package daos;

import java.util.List;

public interface Dao<T, P> {
   List<T> findAll();
   T finById(P id);
   T update(T entity);
   void delete(T entity);
   void save(T entity);
}