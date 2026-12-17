
-- LeadFlow AI
-- V2: Fictional institution and demonstration course catalogue.
-- All fees, batches, capacities and enrolments are fictional.

-- 1. Demo institution
INSERT INTO institution (
    id,
    code,
    name,
    country_code,
    timezone,
    status
) VALUES (
    '11111111-1111-4111-8111-111111111111',
    'NORTHSTAR-PUNE',
    'Northstar Skills Academy',
    'IN',
    'Asia/Kolkata',
    'ACTIVE'
);

-- 2. Course catalogue
INSERT INTO course (
    id,
    institution_id,
    code,
    name,
    description,
    duration_weeks,
    fee_amount,
    max_discount_amount,
    currency_code,
    status,
    sort_order
) VALUES
(
    '22222222-2222-4222-8222-222222222221',
    '11111111-1111-4111-8111-111111111111',
    'JAVA-FS',
    'Java Full Stack',
    'Fictional instructor-led program covering Java, Spring Boot, REST APIs, SQL and React fundamentals.',
    24,
    48000.00,
    5000.00,
    'INR',
    'ACTIVE',
    1
),
(
    '22222222-2222-4222-8222-222222222222',
    '11111111-1111-4111-8111-111111111111',
    'PY-DEV',
    'Python Development',
    'Fictional practical program covering Python programming, object-oriented development, APIs and database fundamentals.',
    16,
    32000.00,
    3000.00,
    'INR',
    'ACTIVE',
    2
),
(
    '22222222-2222-4222-8222-222222222223',
    '11111111-1111-4111-8111-111111111111',
    'DATA-SCI',
    'Data Science',
    'Fictional program covering Python, data analysis, statistics, visualisation and introductory machine learning.',
    24,
    55000.00,
    5000.00,
    'INR',
    'ACTIVE',
    3
),
(
    '22222222-2222-4222-8222-222222222224',
    '11111111-1111-4111-8111-111111111111',
    'AI-ML',
    'AI/ML',
    'Fictional applied program covering machine learning, model evaluation, neural network fundamentals and AI applications.',
    28,
    65000.00,
    7500.00,
    'INR',
    'ACTIVE',
    4
),
(
    '22222222-2222-4222-8222-222222222225',
    '11111111-1111-4111-8111-111111111111',
    'WEB-DEV',
    'Web Development',
    'Fictional practical program covering HTML, CSS, JavaScript, responsive interfaces and modern frontend development.',
    18,
    38000.00,
    4000.00,
    'INR',
    'ACTIVE',
    5
);

-- 3. One fictional January 2027 batch per course
-- All end dates correspond to their respective course durations.

INSERT INTO course_batch (
    id,
    institution_id,
    course_id,
    batch_code,
    delivery_mode,
    location_label,
    start_date,
    end_date,
    seat_capacity,
    seats_enrolled,
    status
) VALUES
(
    '33333333-3333-4333-8333-333333333331',
    '11111111-1111-4111-8111-111111111111',
    '22222222-2222-4222-8222-222222222221',
    'JAVA-FS-2027-JAN',
    'HYBRID',
    'Northstar Pune Campus (Fictional)',
    '2027-01-11',
    '2027-06-28',
    30,
    8,
    'ENROLLMENT_OPEN'
),
(
    '33333333-3333-4333-8333-333333333332',
    '11111111-1111-4111-8111-111111111111',
    '22222222-2222-4222-8222-222222222222',
    'PY-DEV-2027-JAN',
    'ONLINE',
    NULL,
    '2027-01-11',
    '2027-05-03',
    25,
    5,
    'ENROLLMENT_OPEN'
),
(
    '33333333-3333-4333-8333-333333333333',
    '11111111-1111-4111-8111-111111111111',
    '22222222-2222-4222-8222-222222222223',
    'DATA-SCI-2027-JAN',
    'CLASSROOM',
    'Northstar Pune Campus (Fictional)',
    '2027-01-11',
    '2027-06-28',
    24,
    6,
    'ENROLLMENT_OPEN'
),
(
    '33333333-3333-4333-8333-333333333334',
    '11111111-1111-4111-8111-111111111111',
    '22222222-2222-4222-8222-222222222224',
    'AI-ML-2027-JAN',
    'HYBRID',
    'Northstar Pune Campus (Fictional)',
    '2027-01-11',
    '2027-07-26',
    20,
    4,
    'ENROLLMENT_OPEN'
),
(
    '33333333-3333-4333-8333-333333333335',
    '11111111-1111-4111-8111-111111111111',
    '22222222-2222-4222-8222-222222222225',
    'WEB-DEV-2027-JAN',
    'ONLINE',
    NULL,
    '2027-01-11',
    '2027-05-17',
    30,
    10,
    'ENROLLMENT_OPEN'
);
