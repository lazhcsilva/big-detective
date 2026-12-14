-- NULL herda a configuração do servidor. Texto vazio desativa os prefixos deste projeto.
ALTER TABLE project ADD COLUMN application_packages TEXT;
