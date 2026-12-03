-- Normalize quoted identifiers created by the Supabase table editor.
-- Renames preserve every row and make the columns match the Java mappings.
DO $$ BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public' AND table_name='pacientes' AND column_name='SUBJECT_ID')
     AND NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public' AND table_name='pacientes' AND column_name='subject_id') THEN
    ALTER TABLE public.pacientes RENAME COLUMN "SUBJECT_ID" TO subject_id;
  END IF;
END $$;

DO $$ BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public' AND table_name='pacientes_h2' AND column_name='Nombre')
     AND NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public' AND table_name='pacientes_h2' AND column_name='nombre') THEN
    ALTER TABLE public.pacientes_h2 RENAME COLUMN "Nombre" TO nombre;
  END IF;
  IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public' AND table_name='pacientes_h2' AND column_name='Apellido')
     AND NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public' AND table_name='pacientes_h2' AND column_name='apellido') THEN
    ALTER TABLE public.pacientes_h2 RENAME COLUMN "Apellido" TO apellido;
  END IF;
  IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public' AND table_name='pacientes_h2' AND column_name='SUBJECT_ID')
     AND NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public' AND table_name='pacientes_h2' AND column_name='subject_id') THEN
    ALTER TABLE public.pacientes_h2 RENAME COLUMN "SUBJECT_ID" TO subject_id;
  END IF;
END $$;

DO $$ BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public' AND table_name='registro_paciente' AND column_name='SUBJECT_ID')
     AND NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema='public' AND table_name='registro_paciente' AND column_name='subject_id') THEN
    ALTER TABLE public.registro_paciente RENAME COLUMN "SUBJECT_ID" TO subject_id;
  END IF;
END $$;
