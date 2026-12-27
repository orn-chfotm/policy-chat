alter table index_cleanups drop constraint index_cleanups_board_id_post_id_fkey;
alter table index_cleanups add constraint fk_index_cleanups_board foreign key (board_id) references boards (board_id);
alter table posts drop constraint posts_source_post_id_fkey;
alter table posts add constraint fk_posts_source_post foreign key (source_post_id) references posts (post_id) on delete set null;
