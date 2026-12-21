CREATE TABLE config.release_track_test_projects
(
    group_id        VARCHAR(255) NOT NULL,
    track_id        VARCHAR(255) NOT NULL,
    test_project_id VARCHAR(255) NOT NULL,
    PRIMARY KEY (group_id, track_id, test_project_id),
    FOREIGN KEY (group_id, track_id) REFERENCES config.release_tracks (group_id, track_id) ON DELETE CASCADE,
    FOREIGN KEY (group_id, test_project_id) REFERENCES config.test_projects (group_id, test_project_id)
);
