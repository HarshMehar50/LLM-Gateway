-- Which model smart routing chose and why, such as "powerful: code, debugging". Null if the caller named a model.
alter table request_log add column routing text;
