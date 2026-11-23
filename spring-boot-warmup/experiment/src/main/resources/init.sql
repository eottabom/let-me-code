create table if not exists users (id bigint primary key, name varchar(50) not null);
insert ignore into users (id, name) values (1, 'eottabom'), (2, 'spring'), (3, 'jvm');
