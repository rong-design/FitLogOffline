"""Build a deterministic large offline dataset and benchmark indexed summary queries."""
from pathlib import Path
import sqlite3, random, time, json

ROOT=Path(__file__).resolve().parents[1];OUT=ROOT/'build'/'performance';OUT.mkdir(parents=True,exist_ok=True);DB=OUT/'fitlog_perf.db'
if DB.exists(): DB.unlink()
r=random.Random(20260725);c=sqlite3.connect(DB);c.executescript('''
PRAGMA journal_mode=WAL; PRAGMA synchronous=OFF;
CREATE TABLE exercises(id TEXT PRIMARY KEY,name TEXT,muscle TEXT,equipment TEXT);
CREATE TABLE foods(id TEXT PRIMARY KEY,name TEXT,category TEXT,kcal REAL,protein REAL,carbs REAL,fat REAL);
CREATE TABLE workouts(id INTEGER PRIMARY KEY,date_day INTEGER,name TEXT,completed INTEGER);
CREATE INDEX workouts_day ON workouts(date_day);
CREATE TABLE sets(id INTEGER PRIMARY KEY,workout_id INTEGER,exercise_id TEXT,weight REAL,reps INTEGER,rir REAL,completed INTEGER);
CREATE INDEX sets_workout ON sets(workout_id); CREATE INDEX sets_exercise ON sets(exercise_id);
CREATE TABLE food_entries(id INTEGER PRIMARY KEY,date_day INTEGER,food_id TEXT,grams REAL,kcal REAL);
CREATE INDEX food_day ON food_entries(date_day); CREATE INDEX food_food ON food_entries(food_id);
CREATE TABLE body_records(id INTEGER PRIMARY KEY,date_day INTEGER,weight REAL);
CREATE INDEX body_day ON body_records(date_day);
''')
c.executemany('INSERT INTO exercises VALUES(?,?,?,?)',[(f'e{i}',f'性能动作{i}',f'肌群{i%22}',f'器械{i%28}') for i in range(800)])
c.executemany('INSERT INTO foods VALUES(?,?,?,?,?,?,?)',[(f'f{i}',f'性能食材{i}',f'分类{i%18}',50+i%500,1+i%30,1+i%80,i%40) for i in range(1000)])
start=19000
c.executemany('INSERT INTO workouts VALUES(?,?,?,1)',[(i,start+r.randrange(1825),f'训练{i}') for i in range(1,2001)])
c.executemany('INSERT INTO sets VALUES(?,?,?,?,?,?,1)',[(i,1+(i-1)%2000,f'e{i%800}',10+(i%190),1+(i%15),i%5) for i in range(1,50001)])
c.executemany('INSERT INTO food_entries VALUES(?,?,?,?,?)',[(i,start+(i%1825),f'f{i%1000}',50+(i%350),(50+i%500)*(50+(i%350))/100) for i in range(1,50001)])
c.executemany('INSERT INTO body_records VALUES(?,?,?)',[(i,start+(i%1825),60+(i%250)/10) for i in range(1,2001)])
c.commit();c.execute('ANALYZE');c.commit()
queries={'dashboard':'SELECT date_day,COUNT(*),SUM(kcal) FROM food_entries WHERE date_day BETWEEN ? AND ? GROUP BY date_day','exercise_search':"SELECT id,name FROM exercises WHERE name LIKE ? LIMIT 50",'training_summary':'SELECT w.date_day,COUNT(s.id),SUM(s.weight*s.reps) FROM workouts w JOIN sets s ON s.workout_id=w.id WHERE w.date_day BETWEEN ? AND ? GROUP BY w.date_day'}
times={}
for name,sql in queries.items():
 args=('%动作1%',) if name=='exercise_search' else (start+1818,start+1824);t=time.perf_counter();
 for _ in range(100): list(c.execute(sql,args))
 times[name]=round((time.perf_counter()-t)*10,3)
counts={t:c.execute(f'SELECT COUNT(*) FROM {t}').fetchone()[0] for t in ('exercises','foods','workouts','sets','food_entries','body_records')}
report={'database':str(DB),'counts':counts,'average_ms':times,'five_year_days':1825};(OUT/'report.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8');print(json.dumps(report,ensure_ascii=False));c.close()
